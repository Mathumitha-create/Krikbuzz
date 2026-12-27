package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.krikbuzz.entity.User;
import com.krikbuzz.exception.Problem;
import com.krikbuzz.repository.Users;
import com.krikbuzz.service.*;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

class GoogleJwtSignatureTest {
  @Test void validatesSignatureAndNonceWithoutTrustingUnsignedClaims() throws Exception {
    var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
    var trusted = generator.generateKeyPair(); var attacker = generator.generateKeyPair();
    var users = mock(Users.class);
    var user = new User(); user.id = "fan";
    when(users.findByGoogleSubject("google-sub")).thenReturn(Optional.of(user));
    var service = new GoogleAuthService("client", users, mock(AuthService.class));
    var decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) trusted.getPublic()).build();
    decoder.setJwtValidator(new GoogleTokenValidator("client"));
    ReflectionTestUtils.setField(service, "decoder", decoder);
    assertSame(user, service.authenticate(sign(trusted), "expected-nonce"));
    clearInvocations(users);
    assertThrows(Problem.class, () -> service.authenticate(sign(attacker), "expected-nonce"));
    assertThrows(Problem.class, () -> service.authenticate(sign(trusted), "wrong-nonce"));
    verifyNoInteractions(users);
  }
  private String sign(KeyPair pair) throws Exception {
    var claims = new JWTClaimsSet.Builder().issuer("https://accounts.google.com")
        .subject("google-sub").audience("client").issueTime(Date.from(Instant.now().minusSeconds(10)))
        .expirationTime(Date.from(Instant.now().plusSeconds(300))).claim("nonce", "expected-nonce")
        .claim("email", "fan@example.com").claim("email_verified", true).build();
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
    jwt.sign(new RSASSASigner(pair.getPrivate()));
    return jwt.serialize();
  }
}
