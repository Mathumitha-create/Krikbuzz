package com.krikbuzz.config;

import com.krikbuzz.websocket.Hub;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.*;

@Configuration
@EnableWebSocket
public class WebSockets implements WebSocketConfigurer {
  private final Hub hub;

  @Value("${app.frontend-url}")
  String origin;

  public WebSockets(Hub h) {
    hub = h;
  }

  public void registerWebSocketHandlers(WebSocketHandlerRegistry r) {
    r.addHandler(hub, "/ws").setAllowedOrigins(java.util.Arrays.stream(origin.split(",")).map(String::trim)
        .filter(x -> !x.isEmpty()).toArray(String[]::new));
  }
}
