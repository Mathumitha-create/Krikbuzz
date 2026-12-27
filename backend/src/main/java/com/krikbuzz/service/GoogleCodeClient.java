package com.krikbuzz.service;

import com.krikbuzz.exception.Problem;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class GoogleCodeClient {
  private final GoogleOAuthSettings settings;
  private final Json json;
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

  public GoogleCodeClient(GoogleOAuthSettings settings, Json json) { this.settings = settings; this.json = json; }

  public String exchange(String code, String verifier) {
    if (code == null || code.isBlank() || code.length() > 4096) throw new Problem(400, "Invalid Google authorization code.");
    String body = Map.of("client_id", settings.clientId, "client_secret", settings.clientSecret,
        "redirect_uri", settings.redirectUri, "grant_type", "authorization_code",
        "code", code, "code_verifier", verifier).entrySet().stream()
        .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
            + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    try {
      var request = HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token"))
          .timeout(Duration.ofSeconds(12)).header("Content-Type", "application/x-www-form-urlencoded")
          .POST(HttpRequest.BodyPublishers.ofString(body)).build();
      var response = http.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() >= 500 || response.statusCode() == 429) throw new Problem(503, "Google sign-in is temporarily unavailable.");
      if (response.statusCode() != 200) throw new Problem(401, "Google authorization expired or was rejected. Please try again.");
      Object token = json.object(response.body()).get("id_token");
      if (!(token instanceof String value) || value.isBlank()) throw new Problem(401, "Google did not provide an identity token.");
      return value;
    } catch (Problem e) { throw e; }
    catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new Problem(503, "Google sign-in was interrupted. Please try again."); }
    catch (Exception e) { throw new Problem(503, "Could not reach Google. Please try again."); }
  }
}
