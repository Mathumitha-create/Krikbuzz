package com.krikbuzz.service;

import java.net.URI;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GoogleOAuthSettings {
  public final String clientId;
  final String clientSecret;
  public final String redirectUri;
  public final String frontendCallback;
  private final String frontendOrigins;

  public GoogleOAuthSettings(
      @Value("${app.google-client-id:}") String clientId,
      @Value("${app.google-client-secret:}") String secret,
      @Value("${app.google-redirect-uri:}") String redirect,
      @Value("${app.google-frontend-callback-url:}") String frontendCallback,
      @Value("${app.frontend-url}") String frontendOrigins) {
    this.clientId = clientId.trim();
    this.clientSecret = secret.trim();
    this.redirectUri = redirect.trim();
    this.frontendCallback = frontendCallback.trim();
    this.frontendOrigins = frontendOrigins;
  }

  public boolean enabled() {
    return !clientId.isBlank() && !clientSecret.isBlank()
        && endpoint(redirectUri, "/api/auth/google/callback")
        && endpoint(frontendCallback, "/auth/google/callback")
        && Arrays.stream(frontendOrigins.split(",")).map(String::trim)
            .anyMatch(origin -> origin.equals(frontendOrigin()));
  }

  public String frontendOrigin() {
    try {
      var uri = URI.create(frontendCallback);
      return uri.getScheme() + "://" + uri.getRawAuthority();
    } catch (IllegalArgumentException e) { return ""; }
  }

  public boolean secureCookie() { return redirectUri.startsWith("https://"); }

  private boolean endpoint(String value, String path) {
    try {
      var uri = URI.create(value);
      boolean https = "https".equals(uri.getScheme());
      boolean local = "http".equals(uri.getScheme())
          && ("localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost()));
      return (https || local) && uri.getHost() != null && uri.getUserInfo() == null
          && uri.getQuery() == null && uri.getFragment() == null && path.equals(uri.getPath());
    } catch (IllegalArgumentException e) { return false; }
  }
}
