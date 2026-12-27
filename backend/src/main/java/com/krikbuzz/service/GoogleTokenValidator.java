package com.krikbuzz.service;

import java.time.Duration;
import java.util.Set;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;

public class GoogleTokenValidator implements OAuth2TokenValidator<Jwt> {
  private final String clientId;
  private final JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ofSeconds(30));

  public GoogleTokenValidator(String clientId) { this.clientId = clientId; }

  @Override
  public OAuth2TokenValidatorResult validate(Jwt token) {
    String issuer = token.getClaimAsString("iss");
    String azp = token.getClaimAsString("azp");
    var audiences = token.getAudience();
    boolean valid = !clientId.isBlank()
        && Set.of("accounts.google.com", "https://accounts.google.com").contains(issuer == null ? "" : issuer)
        && audiences != null && audiences.contains(clientId)
        && (audiences.size() == 1 || clientId.equals(azp))
        && (azp == null || clientId.equals(azp))
        && token.getExpiresAt() != null && token.getIssuedAt() != null
        && !token.getIssuedAt().isAfter(java.time.Instant.now().plusSeconds(30))
        && token.getSubject() != null && !token.getSubject().isBlank();
    if (!valid) return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    return timestamps.validate(token);
  }
}
