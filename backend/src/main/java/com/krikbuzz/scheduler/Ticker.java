package com.krikbuzz.scheduler;

import com.krikbuzz.repository.Matches;
import com.krikbuzz.simulator.Simulator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class Ticker {
  private final Simulator simulator;
  private final Matches matches;

  @Value("${app.simulator-enabled}")
  boolean enabled;

  public Ticker(Simulator s, Matches m) {
    simulator = s;
    matches = m;
  }

  @Scheduled(fixedRateString = "${app.simulator-interval-ms}", initialDelay = 4000)
  public void tick() {
    if (enabled && matches.existsById("demo"))
      try {
        simulator.tick("demo", false);
      } catch (Exception e) {
        org.slf4j.LoggerFactory.getLogger(Ticker.class)
            .warn("Simulator tick failed: {}", e.getClass().getSimpleName());
      }
  }
}
