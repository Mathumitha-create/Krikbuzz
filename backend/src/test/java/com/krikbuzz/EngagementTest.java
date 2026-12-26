package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.krikbuzz.ai.Grounding;
import com.krikbuzz.exception.Problem;
import com.krikbuzz.service.RateLimiter;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

class EngagementTest {
  @Test
  void allowsFiveAttemptsAndRejectsSixth() throws Exception {
    var r = new RateLimiter(mock(StringRedisTemplate.class));
    for (int n = 0; n < 5; n++) r.check("u", 5, 60);
    assertEquals(429, assertThrows(Problem.class, () -> r.check("u", 5, 60)).status);
    r.check("other", 5, 60);
    Thread.sleep(80);
    r.check("u", 5, 60);
  }

  @Test
  void validatesActualClaimsRatherThanOnlyNumericalTokens() {
    var b = new HashMap<String, Object>();
    b.put("event", "SIX");
    b.put("bowler", "Mitchell Starc");
    b.put("batsman", "Virat Kohli");
    b.put("totalRuns", 6);
    b.put("score", Map.of("runs", 100, "wickets", 2, "overs", "10.2"));
    var verified = Grounding.commentaryChoices(b);
    assertEquals(verified.getFirst(), Grounding.validated(verified.getFirst(), verified));
    assertThrows(
        IllegalArgumentException.class,
        () -> Grounding.validated("Kohli hits a cover drive for 6.", verified));
    assertThrows(
        IllegalArgumentException.class,
        () -> Grounding.validated("Kohli has 100 wickets.", verified));
  }
}
