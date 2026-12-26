package com.krikbuzz.service;

import com.krikbuzz.entity.User;
import com.krikbuzz.exception.Problem;
import com.krikbuzz.repository.Users;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
  private final Users users;
  private final BCryptPasswordEncoder passwords;
  private final JwtEncoder encoder;
  private final long expiration;

  public AuthService(
      Users u, BCryptPasswordEncoder p, JwtEncoder e, @Value("${app.jwt-expiration-ms}") long ms) {
    users = u;
    passwords = p;
    encoder = e;
    expiration = ms;
  }

  public User create(String name, String email, String password, String role) {
    email = email.trim().toLowerCase(Locale.ROOT);
    if (users.findByEmail(email).isPresent()) throw new Problem(409, "Email already registered");
    if (password.length() < 12
        || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72
        || !password.matches("(?s).*[A-Z].*")
        || !password.matches("(?s).*[a-z].*")
        || !password.matches("(?s).*[0-9].*")
        || !password.matches("(?s).*[^A-Za-z0-9].*"))
      throw new Problem(
          400, "Password needs 12–72 characters, upper/lowercase letters, a number and a symbol");
    var u = new User();
    u.id = UUID.randomUUID().toString();
    u.name = name.trim();
    u.email = email;
    u.passwordHash = passwords.encode(password);
    u.role = role;
    return users.saveAndFlush(u);
  }

  public Map<String, Object> login(String email, String password) {
    var u =
        users
            .findByEmail(email.trim().toLowerCase(Locale.ROOT))
            .orElseThrow(() -> new Problem(401, "Invalid email or password"));
    if (!passwords.matches(password, u.passwordHash))
      throw new Problem(401, "Invalid email or password");
    return response(u);
  }

  public Map<String, Object> response(User u) {
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("krikbuzz-live")
            .issuedAt(now)
            .expiresAt(now.plusMillis(expiration))
            .subject(u.id)
            .claim("scope", u.role)
            .build();
    return Map.of(
        "token",
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue(),
        "user",
        u.view());
  }
}
