package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.entity.User;
import com.krikbuzz.exception.Problem;
import com.krikbuzz.service.*;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

@ActiveProfiles("test")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:google-flow;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt-secret=oauth-test-secret-at-least-thirty-two-characters",
    "app.google-client-id=client.apps.googleusercontent.com", "app.google-client-secret=test-only",
    "app.google-redirect-uri=https://backend.example/api/auth/google/callback",
    "app.google-frontend-callback-url=https://frontend.example/auth/google/callback",
    "app.frontend-url= https://frontend.example , https://second.example ", "app.redis-enabled=false", "app.simulator-enabled=false"
})
@AutoConfigureMockMvc
class GoogleOAuthFlowTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired AuthService auth;
  @Autowired JdbcTemplate db;
  @MockitoBean GoogleCodeClient codes;
  @MockitoBean GoogleAuthService google;
  @org.springframework.test.context.bean.override.mockito.MockitoSpyBean RateLimiter limits;
  User user;

  @BeforeEach void setup() {
    user = auth.create("Google Fan", UUID.randomUUID() + "@example.com", "TestPassword123!", "FAN");
    when(google.clientId()).thenReturn("client.apps.googleusercontent.com");
    when(codes.exchange(eq("valid-code"), anyString())).thenReturn("identity-token");
    when(google.authenticate(eq("identity-token"), anyString())).thenReturn(user);
  }
  record Start(String state, String nonce, String verifier, String flow, Cookie cookie) {}
  Start start() throws Exception {
    String verifier = GoogleOAuthStore.randomToken(), flow = GoogleOAuthStore.randomToken();
    var response = mvc.perform(get("/api/auth/google/start").param("challenge", GoogleOAuthStore.challenge(verifier))
        .param("flow", flow).param("mode", "popup")).andExpect(status().isFound()).andReturn().getResponse();
    String location = response.getRedirectedUrl();
    assertTrue(location.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"));
    var params = UriComponentsBuilder.fromUriString(location).build().getQueryParams();
    assertEquals("S256", params.getFirst("code_challenge_method"));
    assertNotNull(params.getFirst("code_challenge"));
    String cookieHeader = response.getHeader("Set-Cookie");
    assertTrue(cookieHeader.contains("HttpOnly")); assertTrue(cookieHeader.contains("Secure")); assertTrue(cookieHeader.contains("SameSite=Lax"));
    String[] pair = cookieHeader.split(";", 2)[0].split("=", 2);
    return new Start(params.getFirst("state"), params.getFirst("nonce"), verifier, flow, new Cookie(pair[0], pair[1]));
  }
  Map<String,String> callback(Start start) throws Exception {
    var response = mvc.perform(get("/api/auth/google/callback").param("code", "valid-code")
        .param("state", start.state()).cookie(start.cookie())).andExpect(status().isFound()).andReturn().getResponse();
    var location = URI.create(response.getRedirectedUrl());
    assertEquals("https://frontend.example/auth/google/callback", location.toString().split("#")[0]);
    assertFalse(location.toString().contains("identity-token"));
    var result = new HashMap<String,String>();
    for (String entry : location.getFragment().split("&")) { var pair = entry.split("=", 2); result.put(pair[0], pair[1]); }
    return result;
  }
  @Test void callbackChecksNonceAndTicketRequiresVerifierAndIsSingleUse() throws Exception {
    var start = start(); var result = callback(start);
    verify(google).authenticate("identity-token", start.nonce());
    assertEquals(start.flow(), result.get("flow"));
    assertNotNull(result.get("ticket"));
    mvc.perform(post("/api/auth/google/exchange").contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(Map.of("ticket", result.get("ticket"), "verifier", GoogleOAuthStore.randomToken()))))
        .andExpect(status().isBadRequest());
    var request = json.writeValueAsString(Map.of("ticket", result.get("ticket"), "verifier", start.verifier()));
    mvc.perform(post("/api/auth/google/exchange").contentType(MediaType.APPLICATION_JSON).content(request))
        .andExpect(status().isOk()).andExpect(jsonPath("token").isString()).andExpect(jsonPath("user.role").value("FAN"));
    mvc.perform(post("/api/auth/google/exchange").contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isBadRequest());
    assertEquals("invalid_state", callback(start).get("error"));
  }
  @Test void rejectsMissingCookieForgedStateAndExpiredState() throws Exception {
    var start = start();
    var response = mvc.perform(get("/api/auth/google/callback").param("state", start.state()).param("code", "valid-code"))
        .andExpect(status().isFound()).andReturn().getResponse();
    assertTrue(response.getRedirectedUrl().contains("error=invalid_state"));
    mvc.perform(get("/api/auth/google/callback").param("state", GoogleOAuthStore.randomToken())
        .param("code", "valid-code").cookie(start.cookie())).andExpect(status().isFound())
        .andExpect(redirectedUrl("https://frontend.example/auth/google/callback#error=invalid_state"));
    verifyNoInteractions(codes);
    db.update("update google_oauth_flows set expires_at=DATEADD('SECOND',-1,CURRENT_TIMESTAMP)");
    assertEquals("invalid_state", callback(start).get("error"));
  }
  @Test void cancellationAndProviderFailuresDoNotCreateSession() throws Exception {
    var start = start();
    var response = mvc.perform(get("/api/auth/google/callback").param("state", start.state())
        .param("error", "access_denied").cookie(start.cookie())).andExpect(status().isFound()).andReturn().getResponse();
    assertTrue(response.getRedirectedUrl().contains("error=cancelled"));
    verifyNoInteractions(codes);
    var next = start();
    when(codes.exchange(eq("valid-code"), anyString())).thenThrow(new Problem(503, "Unavailable"));
    assertEquals("provider_unavailable", callback(next).get("error"));
  }
  @Test void rateLimiterOutageReturnsSafeFrontendErrorWithoutStartingOAuth() throws Exception {
    doThrow(new Problem(503, "Rate limiter temporarily unavailable")).when(limits)
        .check(startsWith("google-start:"), eq(20), eq(60000L));
    String flow = GoogleOAuthStore.randomToken();
    mvc.perform(get("/api/auth/google/start").param("challenge", GoogleOAuthStore.randomToken())
        .param("flow", flow).param("mode", "popup")).andExpect(status().isFound())
        .andExpect(redirectedUrl("https://frontend.example/auth/google/callback#error=provider_unavailable&flow=" + flow + "&mode=popup"));
    verifyNoInteractions(codes);
  }
  @Test void productionCorsAllowsConfiguredOriginAndRejectsForeignOrigin() throws Exception {
    mvc.perform(options("/api/auth/google/exchange").header("Origin", "https://frontend.example")
        .header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", "content-type"))
        .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "https://frontend.example"));
    mvc.perform(options("/api/auth/google/exchange").header("Origin", "https://attacker.example")
        .header("Access-Control-Request-Method", "POST")).andExpect(status().isForbidden());
  }
  @Test void publicConfigurationNeverReturnsClientSecret() throws Exception {
    mvc.perform(get("/api/auth/google/config")).andExpect(status().isOk())
        .andExpect(jsonPath("redirectEnabled").value(true)).andExpect(jsonPath("clientSecret").doesNotExist());
  }
}
