package com.krikbuzz.controller;

import com.krikbuzz.exception.Problem;
import com.krikbuzz.repository.Users;
import com.krikbuzz.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping("/api/auth/google")
public class GoogleOAuthController {
  private final GoogleOAuthSettings settings;
  private final GoogleOAuthStore store;
  private final GoogleCodeClient codes;
  private final GoogleAuthService google;
  private final AuthService auth;
  private final Users users;
  private final RateLimiter limits;

  public GoogleOAuthController(GoogleOAuthSettings settings, GoogleOAuthStore store,
      GoogleCodeClient codes, GoogleAuthService google, AuthService auth, Users users, RateLimiter limits) {
    this.settings = settings; this.store = store; this.codes = codes; this.google = google;
    this.auth = auth; this.users = users; this.limits = limits;
  }

  @GetMapping("/start")
  public ResponseEntity<Void> start(@RequestParam String challenge, @RequestParam String flow,
      @RequestParam(defaultValue = "redirect") String mode, HttpServletRequest request) {
    if (!settings.enabled()) throw new Problem(503, "Google sign-in is temporarily unavailable. Please use email.");
    if (!GoogleOAuthStore.tokenFormat(challenge) || !GoogleOAuthStore.tokenFormat(flow)
        || !Set.of("popup", "redirect").contains(mode)) throw new Problem(400, "Invalid Google sign-in request.");
    try {
      limits.check("google-start:" + request.getRemoteAddr(), 20, 60000);
      var state = store.begin(challenge, flow, mode);
      String location = UriComponentsBuilder.fromUriString("https://accounts.google.com/o/oauth2/v2/auth")
          .queryParam("client_id", settings.clientId).queryParam("redirect_uri", settings.redirectUri)
          .queryParam("response_type", "code").queryParam("scope", "openid email profile")
          .queryParam("state", state.state()).queryParam("nonce", state.nonce())
          .queryParam("code_challenge", GoogleOAuthStore.challenge(state.googleVerifier()))
          .queryParam("code_challenge_method", "S256").queryParam("prompt", "select_account")
          .build().encode().toUriString();
      return redirect(location).header(HttpHeaders.SET_COOKIE, cookie(state.state(), state.browser(), 300).toString()).build();
    } catch (Problem e) {
      String reason = e.status == 429 ? "rate_limited" : "provider_unavailable";
      return redirect(settings.frontendCallback + "#error=" + reason + "&flow=" + flow + "&mode=" + mode).build();
    } catch (Exception e) {
      org.slf4j.LoggerFactory.getLogger(getClass()).warn("Google OAuth start failed: {}", e.getClass().getSimpleName());
      return redirect(settings.frontendCallback + "#error=provider_unavailable&flow=" + flow + "&mode=" + mode).build();
    }
  }

  @GetMapping("/callback")
  public ResponseEntity<Void> callback(@RequestParam(required = false) String code,
      @RequestParam(required = false) String state, @RequestParam(required = false) String error,
      HttpServletRequest request) {
    if (!settings.enabled()) throw new Problem(503, "Google sign-in is temporarily unavailable.");
    GoogleOAuthStore.Flow flow = null;
    String ticket = null;
    String resultError = null;
    try {
      String browser = null;
      if (GoogleOAuthStore.tokenFormat(state) && request.getCookies() != null)
        for (var cookie : request.getCookies())
          if (cookie.getName().equals(cookieName(state))) browser = cookie.getValue();
      flow = store.claimCallback(state, browser);
      if (error != null) resultError = "access_denied".equals(error) ? "cancelled" : "provider_error";
      else {
        String token = codes.exchange(code, flow.googleVerifier());
        var user = google.authenticate(token, flow.nonce());
        ticket = store.finish(flow, user.id);
      }
    } catch (Problem e) {
      resultError = flow == null ? "invalid_state" : e.status == 409 ? "account_exists"
          : e.status == 503 ? "provider_unavailable" : "invalid_credential";
    } catch (Exception e) {
      resultError = "provider_unavailable";
      org.slf4j.LoggerFactory.getLogger(getClass()).warn("Google OAuth callback failed: {}", e.getClass().getSimpleName());
    }
    String fragment = "error=" + (resultError == null ? "provider_error" : resultError);
    if (ticket != null) fragment = "ticket=" + ticket;
    if (flow != null) fragment += "&flow=" + flow.frontendFlow() + "&mode=" + flow.mode();
    var response = redirect(settings.frontendCallback + "#" + fragment);
    if (GoogleOAuthStore.tokenFormat(state)) response.header(HttpHeaders.SET_COOKIE, cookie(state, "", 0).toString());
    return response.build();
  }

  public record Exchange(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String ticket,
                         @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String verifier) {}

  @PostMapping("/exchange")
  public ResponseEntity<?> exchange(@Valid @RequestBody Exchange exchange, HttpServletRequest request) {
    limits.check("google-exchange:" + request.getRemoteAddr(), 30, 60000);
    String userId = store.redeem(exchange.ticket(), exchange.verifier());
    var user = users.findById(userId).orElseThrow(() -> new Problem(401, "Google account is no longer available."));
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auth.response(user));
  }

  private ResponseEntity.BodyBuilder redirect(String location) {
    return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(location))
        .cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer");
  }
  private String cookieName(String state) { return "kb_google_" + state; }
  private ResponseCookie cookie(String state, String value, long seconds) {
    return ResponseCookie.from(cookieName(state), value).httpOnly(true).secure(settings.secureCookie())
        .sameSite("Lax").path("/api/auth/google/callback").maxAge(seconds).build();
  }
}
