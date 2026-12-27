package com.krikbuzz.controller;

import com.krikbuzz.service.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
  private final AuthService auth;
  private final com.krikbuzz.service.RateLimiter limits;

  public AuthController(AuthService a, com.krikbuzz.service.RateLimiter l) {
    auth = a;
    limits = l;
  }

  public record Signup(
      @NotBlank @Size(max = 100) String name,
      @NotBlank @Email @Size(max = 254) String email,
      @NotBlank @Size(max = 72) String password) {
    public Signup {
      name = name == null ? null : name.trim();
      email = email == null ? null : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
  }

  public record Login(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password) {
    public Login {
      email = email == null ? null : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
  }

  public record GoogleLogin(@NotBlank @Size(max = 8192) String credential) {}

  @org.springframework.beans.factory.annotation.Autowired
  private com.krikbuzz.service.GoogleAuthService google;

  @org.springframework.beans.factory.annotation.Autowired
  private com.krikbuzz.service.GoogleOAuthSettings googleOAuthSettings;

  @GetMapping("/google/config")
  public Object googleConfig() {
    return org.springframework.http.ResponseEntity.ok()
        .cacheControl(org.springframework.http.CacheControl.noStore())
        .body(java.util.Map.of("clientId", google.clientId(), "redirectEnabled", googleOAuthSettings.enabled()));
  }

  @PostMapping("/google")
  public Object googleLogin(@Valid @RequestBody GoogleLogin r, jakarta.servlet.http.HttpServletRequest req) {
    limits.check("google-login:" + req.getRemoteAddr(), 20, 60000);
    return google.login(r.credential());
  }

  @PostMapping("/signup")
  public Object signup(@Valid @RequestBody Signup r, jakarta.servlet.http.HttpServletRequest req) {
    limits.check("signup:" + req.getRemoteAddr(), 10, 60000);
    return auth.response(auth.create(r.name(), r.email(), r.password(), "FAN"));
  }

  @PostMapping("/login")
  public Object login(@Valid @RequestBody Login r, jakarta.servlet.http.HttpServletRequest req) {
    limits.check("login:" + req.getRemoteAddr(), 20, 60000);
    return auth.login(r.email(), r.password());
  }
}
