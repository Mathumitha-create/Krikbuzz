package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;

import com.krikbuzz.service.*;
import com.krikbuzz.simulator.Simulator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    properties = {
      "app.jwt-secret=integration-only-secret-more-than-thirty-two-characters",
      "app.simulator-enabled=false",
      "app.redis-enabled=true"
    })
class InfrastructureIT {
  @Container
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  @Container
  static GenericContainer<?> redis =
      new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry p) {
    p.add("spring.datasource.url", postgres::getJdbcUrl);
    p.add("spring.datasource.username", postgres::getUsername);
    p.add("spring.datasource.password", postgres::getPassword);
    p.add(
        "spring.data.redis.url",
        () -> "redis://" + redis.getHost() + ":" + redis.getMappedPort(6379));
  }

  @Autowired MatchService store;
  @Autowired Simulator simulator;
  @Autowired StringRedisTemplate cache;
  @Autowired AuthService auth;

  @Test
  void postgresSequenceAndRedisAreReal() {
    long start = store.get("demo").lastSequence;
    simulator.tick("demo", true);
    simulator.tick("demo", true);
    assertEquals(start + 2, store.get("demo").lastSequence);
    assertEquals(2, store.balls("demo", start, Long.MAX_VALUE).size());
    cache.opsForValue().set("integration", "ok");
    assertEquals("ok", cache.opsForValue().get("integration"));
    var u = auth.create("Integration Fan", "integration@example.com", "SecurePassword123!", "FAN");
    assertEquals("FAN", u.role);
    assertNotNull(auth.login("integration@example.com", "SecurePassword123!").get("token"));
  }
}
