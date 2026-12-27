package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;
import com.krikbuzz.service.GoogleOAuthSettings;
import org.junit.jupiter.api.Test;

class GoogleOAuthSettingsTest {
  @Test void rejectsArbitraryOriginsInsecureRemoteUrlsAndMissingSecret() {
    assertFalse(settings("https://attacker.example/auth/google/callback", "test-only").enabled());
    assertFalse(settings("http://frontend.example/auth/google/callback", "test-only").enabled());
    assertFalse(settings("https://frontend.example/auth/google/callback", "").enabled());
    assertTrue(settings("https://frontend.example/auth/google/callback", "test-only").enabled());
  }
  private GoogleOAuthSettings settings(String callback, String secret) {
    return new GoogleOAuthSettings("client", secret, "https://backend.example/api/auth/google/callback",
        callback, "https://frontend.example");
  }
}
