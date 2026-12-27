package com.krikbuzz;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.krikbuzz.ai.CommentaryWorker;
import com.krikbuzz.ai.Gemini;
import com.krikbuzz.exception.Problem;
import com.krikbuzz.service.AuthService;
import com.krikbuzz.service.ChatService;
import com.krikbuzz.service.MatchService;
import com.krikbuzz.simulator.Simulator;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@org.springframework.test.context.ActiveProfiles("test")
@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:ai;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "app.jwt-secret=ai-tests-only-secret-more-than-thirty-two-characters",
      "app.redis-enabled=false",
      "app.simulator-enabled=false"
    })
class AiIntegrationTest {
  @MockitoBean Gemini gemini;
  @Autowired MatchService store;
  @Autowired ChatService chat;
  @Autowired AuthService auth;
  @Autowired Simulator simulator;
  @Autowired CommentaryWorker worker;

  String fan() {
    return auth.create(
            "AI Test Fan", UUID.randomUUID() + "@example.com", "SecurePassword123!", "FAN")
        .id;
  }

  @Test
  void approvedChatIsPersistedAndPublishedOnlyAfterModeration() {
    when(gemini.generate(anyString(), any()))
        .thenReturn(Map.of("allowed", true, "category", "SAFE"));
    long before = store.db().queryForObject("select count(*) from chat_messages", Long.class);
    chat.send("demo", fan(), "An excellent over of cricket!");
    assertEquals(
        before + 1, store.db().queryForObject("select count(*) from chat_messages", Long.class));
    assertTrue(
        store
                .db()
                .queryForObject(
                    "select count(*) from outbox_events where payload like '%excellent over%'",
                    Long.class)
            > 0);
  }

  @Test
  void rejectedOrUnavailableModerationNeverPersistsChat() {
    long before = store.db().queryForObject("select count(*) from chat_messages", Long.class);
    when(gemini.generate(anyString(), any()))
        .thenReturn(Map.of("allowed", false, "category", "ABUSE"));
    assertEquals(
        422,
        assertThrows(Problem.class, () -> chat.send("demo", fan(), "Untrusted message")).status);
    when(gemini.generate(anyString(), any())).thenThrow(new Problem(503, "AI timeout"));
    assertEquals(
        503,
        assertThrows(Problem.class, () -> chat.send("demo", fan(), "Normal cricket chat")).status);
    assertEquals(
        before, store.db().queryForObject("select count(*) from chat_messages", Long.class));
  }

  @Test
  void delayedAiDoesNotBlockDeliveriesAndGroundedCommentaryIsStored() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    when(gemini.available()).thenReturn(true);
    when(gemini.generate(anyString(), any()))
        .thenAnswer(
            invocation -> {
              Map<?, ?> data = invocation.getArgument(1);
              entered.countDown();
              release.await(3, TimeUnit.SECONDS);
              return Map.of("commentary", ((List<?>) data.get("verifiedSentences")).getFirst());
            });
    long before = store.get("demo").lastSequence;
    simulator.tick("demo", true);
    worker.run();
    assertTrue(entered.await(3, TimeUnit.SECONDS));
    try {
      simulator.tick("demo", true);
      assertEquals(before + 2, store.get("demo").lastSequence);
    } finally {
      release.countDown();
    }
    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(
            () ->
                assertTrue(
                    store
                            .db()
                            .queryForObject(
                                "select count(*) from balls where commentary_status='AI'",
                                Long.class)
                        >= 1));
    when(gemini.available()).thenReturn(false);
  }
}
