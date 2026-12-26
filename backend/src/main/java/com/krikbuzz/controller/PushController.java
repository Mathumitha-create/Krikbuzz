package com.krikbuzz.controller;

import com.krikbuzz.service.PushNotifications;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class PushController {
  private final PushNotifications push;

  public PushController(PushNotifications p) {
    push = p;
  }

  @GetMapping("/push/config")
  public Object config() {
    return push.config();
  }

  public record Keys(
      @NotBlank @Size(max = 200) String p256dh, @NotBlank @Size(max = 100) String auth) {}

  public record Subscription(
      @NotBlank @Size(max = 2048) String endpoint, @Valid @NotNull Keys keys) {}

  @PostMapping("/matches/{id}/push-subscriptions")
  public Object subscribe(
      @PathVariable String id,
      @AuthenticationPrincipal Jwt jwt,
      @Valid @RequestBody Subscription s) {
    return push.subscribe(id, jwt.getSubject(), s.endpoint(), s.keys().p256dh(), s.keys().auth());
  }
}
