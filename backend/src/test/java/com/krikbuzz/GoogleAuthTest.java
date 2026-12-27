package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.krikbuzz.entity.User;
import com.krikbuzz.exception.Problem;
import com.krikbuzz.repository.Users;
import com.krikbuzz.service.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.util.ReflectionTestUtils;

class GoogleAuthTest {
  @Test void disabledAndInvalidTokensAreRejected() {
    var users = mock(Users.class);
    var auth = mock(AuthService.class);
    assertThrows(Problem.class, () -> new GoogleAuthService("", users, auth).login("token"));
    var service = new GoogleAuthService("client", users, auth);
    var decoder = mock(JwtDecoder.class);
    ReflectionTestUtils.setField(service, "decoder", decoder);
    when(decoder.decode("bad")).thenThrow(new BadJwtException("invalid"));
    assertThrows(Problem.class, () -> service.login("bad"));
    verifyNoInteractions(users, auth);
  }
  @Test void createsFanAndRejectsEmailCollisionAndUnverifiedEmail() {
    var users = mock(Users.class);
    var auth = mock(AuthService.class);
    var service = new GoogleAuthService("client", users, auth);
    var decoder = mock(JwtDecoder.class);
    ReflectionTestUtils.setField(service, "decoder", decoder);
    var token = Jwt.withTokenValue("token").header("alg", "RS256")
        .subject("google-sub").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300))
        .claim("email", "fan@example.com").claim("email_verified", true).claim("name", "Fan").build();
    when(decoder.decode("token")).thenReturn(token);
    when(users.findByGoogleSubject("google-sub")).thenReturn(Optional.empty());
    when(users.findByEmail("fan@example.com")).thenReturn(Optional.of(new User()));
    assertThrows(Problem.class, () -> service.login("token"));
    verify(users, never()).saveAndFlush(any());
    when(users.findByEmail("fan@example.com")).thenReturn(Optional.empty());
    when(users.saveAndFlush(any())).thenAnswer(call -> {
      User user = call.getArgument(0);
      assertEquals("FAN", user.role);
      assertEquals("google-sub", user.googleSubject);
      assertEquals("!google-only", user.passwordHash);
      return user;
    });
    when(auth.response(any())).thenReturn(Map.of("token", "session"));
    assertEquals("session", service.login("token").get("token"));
    var unverified = Jwt.withTokenValue("unverified").header("alg", "RS256").subject("other")
        .claim("email_verified", false).build();
    when(decoder.decode("unverified")).thenReturn(unverified);
    assertThrows(Problem.class, () -> service.login("unverified"));
  }
  @Test void oauthNonceMismatchIsRejectedBeforeAccountAccess() {
    var users = mock(Users.class);
    var service = new GoogleAuthService("client", users, mock(AuthService.class));
    var decoder = mock(JwtDecoder.class);
    ReflectionTestUtils.setField(service, "decoder", decoder);
    when(decoder.decode("identity")).thenReturn(Jwt.withTokenValue("identity").header("alg", "RS256")
        .subject("sub").claim("nonce", "different").claim("email_verified", true).build());
    assertThrows(Problem.class, () -> service.authenticate("identity", "expected"));
    verifyNoInteractions(users);
  }

}
