package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;
import com.krikbuzz.service.GoogleTokenValidator;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class GoogleTokenValidatorTest {
  private final GoogleTokenValidator validator = new GoogleTokenValidator("client");
  private Jwt.Builder token() {
    return Jwt.withTokenValue("identity").header("alg", "RS256").subject("google-sub")
        .issuer("https://accounts.google.com").audience(List.of("client"))
        .issuedAt(Instant.now().minusSeconds(60)).expiresAt(Instant.now().plusSeconds(300));
  }
  @Test void acceptsGoogleIssuerAndExpectedAudience() {
    assertFalse(validator.validate(token().build()).hasErrors());
    assertFalse(validator.validate(token().issuer("accounts.google.com").build()).hasErrors());
  }
  @Test void rejectsWrongIssuerAudienceExpiryAndFutureIssueTime() {
    assertTrue(validator.validate(token().issuer("https://attacker.example").build()).hasErrors());
    assertTrue(validator.validate(token().audience(List.of("other")).build()).hasErrors());
    assertTrue(validator.validate(token().issuedAt(Instant.now().minusSeconds(600))
        .expiresAt(Instant.now().minusSeconds(120)).build()).hasErrors());
    assertTrue(validator.validate(token().issuedAt(Instant.now().plusSeconds(120)).build()).hasErrors());
  }
  @Test void rejectsMissingClaimsAndIncorrectAuthorizedParty() {
    assertTrue(validator.validate(Jwt.withTokenValue("identity").header("alg", "RS256").subject("sub").build()).hasErrors());
    assertTrue(validator.validate(token().claim("azp", "other").build()).hasErrors());
    assertTrue(validator.validate(token().audience(List.of("client", "other")).build()).hasErrors());
    assertFalse(validator.validate(token().audience(List.of("client", "other")).claim("azp", "client").build()).hasErrors());
  }
}
