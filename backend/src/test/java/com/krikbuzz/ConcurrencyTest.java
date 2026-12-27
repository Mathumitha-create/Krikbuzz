package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;

import com.krikbuzz.exception.Problem;
import com.krikbuzz.service.*;
import com.krikbuzz.simulator.Simulator;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@org.springframework.test.context.ActiveProfiles("test")
@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:concurrency;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "app.jwt-secret=concurrency-only-secret-more-than-thirty-two-characters",
      "app.redis-enabled=false",
      "app.simulator-enabled=false"
    })
class ConcurrencyTest {
  @Autowired MatchService store;
  @Autowired Simulator simulator;
  @Autowired Predictions predictions;
  @Autowired AuthService auth;

  @Test
  void concurrentWritersNeverReuseSequences() throws Exception {
    long start = store.get("demo").lastSequence;
    try (var pool = Executors.newFixedThreadPool(8)) {
      var tasks = new ArrayList<Callable<Object>>();
      for (int n = 0; n < 24; n++) tasks.add(() -> simulator.tick("demo", true));
      for (var f : pool.invokeAll(tasks)) assertNotNull(f.get());
    }
    var balls = store.balls("demo", start, Long.MAX_VALUE);
    assertEquals(24, balls.size());
    for (int n = 0; n < balls.size(); n++)
      assertEquals(start + n + 1, ((Number) balls.get(n).get("seq")).longValue());
  }

  @Test
  void duplicatePredictionRaceAcceptsOnlyOne() throws Exception {
    var u = auth.create("Race Fan", "race@example.com", "SecurePassword123!", "FAN");
    var s = store.state(store.get("demo"));
    var i = s.active();
    int over = i.legal / 6 + 1 + (i.started ? 1 : 0);
    var successes = new java.util.concurrent.atomic.AtomicInteger();
    try (var pool = Executors.newFixedThreadPool(8)) {
      var tasks = new ArrayList<Callable<Object>>();
      for (int n = 0; n < 12; n++)
        tasks.add(
            () -> {
              try {
                predictions.submit("demo", u.id, i.number, over, "6-10");
                successes.incrementAndGet();
              } catch (Problem | org.springframework.dao.DataIntegrityViolationException expected) {
              }
              return null;
            });
      for (var f : pool.invokeAll(tasks)) f.get();
    }
    assertEquals(1, successes.get());
  }
}
