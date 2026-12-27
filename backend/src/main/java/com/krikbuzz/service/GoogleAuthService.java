package com.krikbuzz.service;

import com.krikbuzz.entity.User;
import com.krikbuzz.exception.Problem;
import com.krikbuzz.repository.Users;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

@Service
public class GoogleAuthService {
  private final String clientId;
  private final JwtDecoder decoder;
  private final Users users;
  private final AuthService auth;

  public GoogleAuthService(@Value("${app.google-client-id:}") String clientId, Users users, AuthService auth) {
    this.clientId = clientId.trim();
    this.users = users;
    this.auth = auth;
    var google = NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
    google.setJwtValidator(new GoogleTokenValidator(this.clientId));
    this.decoder = google;
  }

  public String clientId() { return clientId; }

  public Map<String, Object> login(String credential) {
    return auth.response(authenticate(credential, null));
  }

  public User authenticate(String credential, String expectedNonce) {
    if (clientId.isBlank()) throw new Problem(503, "Google sign-in is not configured yet.");
    final Jwt token;
    try { token = decoder.decode(credential); }
    catch (JwtException | IllegalArgumentException e) { throw new Problem(401, "Google sign-in could not be verified. Please try again."); }
    if (expectedNonce != null && !java.security.MessageDigest.isEqual(
        expectedNonce.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
        java.util.Objects.toString(token.getClaimAsString("nonce"), "")
            .getBytes(java.nio.charset.StandardCharsets.US_ASCII)))
      throw new Problem(401, "Google sign-in nonce could not be verified.");
    if (!Boolean.TRUE.equals(token.getClaimAsBoolean("email_verified")))
      throw new Problem(401, "A verified Google email address is required.");
    String email = token.getClaimAsString("email");
    if (email == null || email.length() > 254 || !email.contains("@"))
      throw new Problem(401, "Google did not provide a valid email address.");
    var existing = users.findByGoogleSubject(token.getSubject());
    if (existing.isPresent()) return existing.get();
    email = email.trim().toLowerCase(Locale.ROOT);
    if (users.findByEmail(email).isPresent())
      throw new Problem(409, "This email already has an account. Please sign in with your password.");
    var user = new User();
    user.id = UUID.randomUUID().toString();
    user.googleSubject = token.getSubject();
    user.email = email;
    String name = token.getClaimAsString("name");
    user.name = name == null || name.isBlank() ? "Cricket fan" : name.substring(0, Math.min(name.length(), 100));
    // No password login is possible for a Google-only account.
    user.passwordHash = "!google-only";
    user.role = "FAN";
    try { return users.saveAndFlush(user); }
    catch (org.springframework.dao.DataIntegrityViolationException e) {
      var concurrent = users.findByGoogleSubject(token.getSubject());
      if (concurrent.isPresent()) return concurrent.get();
      throw new Problem(409, "This email already has an account. Please sign in with your password.");
    }
  }
}
