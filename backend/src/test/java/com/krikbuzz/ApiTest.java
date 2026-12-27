package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.service.MatchService;
import com.krikbuzz.service.Predictions;
import com.krikbuzz.simulator.Simulator;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@org.springframework.test.context.ActiveProfiles("test")
@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "app.jwt-secret=test-only-secret-more-than-thirty-two-characters",
      "app.redis-enabled=false",
      "app.simulator-enabled=false"
    })
@AutoConfigureMockMvc
class ApiTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired Simulator simulator;
  @Autowired MatchService store;
  @Autowired Predictions predictions;

  @Autowired javax.sql.DataSource datasource;
  @Autowired org.flywaydb.core.Flyway flyway;

  @Test
  void flywayUsesApplicationDatasource() {
    assertSame(datasource, flyway.getConfiguration().getDataSource());
  }

  String signup(String email) throws Exception {
    var r =
        mvc.perform(
                post("/api/auth/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"name\":\"Test Fan\",\"email\":\""
                            + email
                            + "\",\"password\":\"SecurePassword123!\",\"role\":\"ADMIN\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.user.role").value("FAN"))
            .andReturn();
    return json.readTree(r.getResponse().getContentAsString()).get("token").asText();
  }

  @Test
  void healthAndAuth() throws Exception {
    mvc.perform(get("/api/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ok"));
    String t = signup("fan@example.com");
    mvc.perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"FAN@example.com\",\"password\":\"SecurePassword123!\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.token").isString());
    mvc.perform(
            post("/api/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Test\",\"email\":\"fan@example.com\",\"password\":\"SecurePassword123!\"}"))
        .andExpect(status().isConflict());
    mvc.perform(post("/api/matches/demo/simulate")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/matches/demo/simulate").header("Authorization", "Bearer " + t))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/admin/status").header("Authorization", "Bearer " + t))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/matches/demo/simulate").header("Authorization", "Bearer invalid"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void persistedSequenceAndReplay() throws Exception {
    long before = store.get("demo").lastSequence;
    simulator.tick("demo", true);
    simulator.tick("demo", true);
    var balls = store.balls("demo", before, Long.MAX_VALUE);
    assertEquals(2, balls.size());
    assertEquals(before + 1, ((Number) balls.getFirst().get("seq")).longValue());
    assertEquals(before + 2, store.get("demo").lastSequence);
    mvc.perform(get("/api/matches/demo/balls?since=" + before))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.balls.length()").value(2));
    mvc.perform(get("/api/matches/missing")).andExpect(status().isNotFound());
  }

  @Test
  void predictionsModerationAndAsk() throws Exception {
    String token = signup("predict@example.com");
    var s = store.state(store.get("demo"));
    var i = s.active();
    int over = i.legal / 6 + 1 + (i.started ? 1 : 0);
    String body = "{\"innings\":" + i.number + ",\"over\":" + over + ",\"bucket\":\"6-10\"}";
    mvc.perform(
            post("/api/matches/demo/predictions")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk());
    mvc.perform(
            post("/api/matches/demo/predictions")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isConflict());
    mvc.perform(
            post("/api/matches/demo/chat")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"you idiot\"}"))
        .andExpect(status().isUnprocessableEntity());
    mvc.perform(
            post("/api/matches/demo/chat")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Great six!\"}"))
        .andExpect(status().isServiceUnavailable());
    mvc.perform(
            post("/api/matches/demo/ask")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"Who is the top scorer?\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.answer").isString())
        .andExpect(jsonPath("$.seq").isNumber());
  }
}
