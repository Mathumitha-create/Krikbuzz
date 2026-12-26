package com.krikbuzz.controller;

import com.krikbuzz.ai.*;
import com.krikbuzz.events.EventBus;
import com.krikbuzz.service.*;
import com.krikbuzz.simulator.Simulator;
import com.krikbuzz.websocket.Hub;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class MatchController {
  private final MatchService store;
  private final Predictions predictions;
  private final ChatService chat;
  private final AskService ask;
  private final Simulator simulator;
  private final Hub hub;
  private final Gemini gemini;
  private final EventBus bus;
  private final CommentaryWorker worker;

  public MatchController(
      MatchService s,
      Predictions p,
      ChatService c,
      AskService a,
      Simulator sim,
      Hub h,
      Gemini g,
      EventBus b,
      CommentaryWorker w) {
    store = s;
    predictions = p;
    chat = c;
    ask = a;
    simulator = sim;
    hub = h;
    gemini = g;
    bus = b;
    worker = w;
  }

  @GetMapping("/health")
  public Object health() {
    return Map.of("status", "ok");
  }

  @GetMapping("/matches")
  public Object matches() {
    return store.matches().findAll().stream().map(store::view).toList();
  }

  @GetMapping("/matches/{id}")
  public Object match(@PathVariable String id) {
    var v = new LinkedHashMap<>(store.view(store.get(id)));
    v.put("aiAvailable", gemini.available());
    return v;
  }

  @GetMapping("/matches/{id}/balls")
  public Object balls(@PathVariable String id, @RequestParam(defaultValue = "0") long since) {
    if (since < 0) throw new com.krikbuzz.exception.Problem(400, "since must be nonnegative");
    return Map.of("balls", store.balls(id, since, Long.MAX_VALUE));
  }

  @GetMapping("/matches/{id}/summaries")
  public Object summaries(@PathVariable String id) {
    var m = store.get(id);
    return store
        .db()
        .query(
            "select innings_number,highlights,status from innings_summaries where match_cycle_id=?"
                + " and status in ('AI','VERIFIED_TEMPLATE') order by innings_number",
            (r, n) ->
                Map.of(
                    "innings",
                    r.getInt(1),
                    "highlights",
                    store.json().read(r.getString(2), List.class),
                    "source",
                    r.getString(3)),
            m.currentCycleId);
  }

  @GetMapping("/matches/{id}/scorecard")
  public Object scorecard(@PathVariable String id) {
    return match(id);
  }

  public record Prediction(
      @Min(1) @Max(2) int innings, @Min(1) @Max(20) int over, @NotBlank String bucket) {}

  @PostMapping("/matches/{id}/predictions")
  public Object predict(
      @PathVariable String id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Prediction p) {
    return predictions.submit(id, jwt.getSubject(), p.innings(), p.over(), p.bucket());
  }

  @GetMapping("/matches/{id}/predictions/me")
  public Object mine(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
    if (jwt == null) throw new com.krikbuzz.exception.Problem(401, "Authentication required");
    return predictions.mine(id, jwt.getSubject());
  }

  @GetMapping("/matches/{id}/leaderboard")
  public Object leaderboard(@PathVariable String id) {
    return store.leaderboard(id);
  }

  @GetMapping("/matches/{id}/chat")
  public Object history(@PathVariable String id) {
    return store.chat(id);
  }

  public record Message(@NotBlank @Size(max = 500) String text) {}

  @PostMapping("/matches/{id}/chat")
  public Object chat(
      @PathVariable String id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Message m) {
    return chat.send(id, jwt.getSubject(), m.text());
  }

  public record Question(@NotBlank @Size(max = 300) String question) {}

  @PostMapping("/matches/{id}/ask")
  public Object ask(
      @PathVariable String id, @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Question q) {
    return ask.ask(id, jwt.getSubject(), q.question());
  }

  @PostMapping("/matches/{id}/simulate")
  public Object simulate(@PathVariable String id) {
    return simulator.tick(id, true);
  }

  @GetMapping("/admin/status")
  public Object status(@AuthenticationPrincipal Jwt jwt) {
    if (jwt == null || !"ADMIN".equals(jwt.getClaimAsString("scope")))
      throw new com.krikbuzz.exception.Problem(
          jwt == null ? 401 : 403, "Administrator access required");
    var m = store.get("demo");
    var v = new LinkedHashMap<String, Object>();
    v.put("match", store.view(m));
    for (String table : List.of("users", "balls", "predictions", "chat_messages"))
      v.put(table, store.db().queryForObject("select count(*) from " + table, Long.class));
    v.put("activeConnections", hub.count());
    v.put("aiQueue", worker.queued());
    v.put(
        "failedAiJobs",
        store
            .db()
            .queryForObject("select count(*) from ai_jobs where status='FAILED'", Long.class));
    v.put(
        "moderatedMessages",
        store
            .db()
            .queryForObject(
                "select count(*) from moderation_audit where allowed=false", Long.class));
    v.put("redisHealthy", bus.redisHealthy);
    v.put("aiAvailable", gemini.available());
    v.put("backendHealth", "ok");
    return v;
  }

  @PostMapping("/admin/ai/retry")
  public Object retry() {
    return Map.of(
        "retried",
        store
            .db()
            .update(
                "update ai_jobs set status='RETRY',attempts=0,retry_at=CURRENT_TIMESTAMP where"
                    + " status='FAILED'"));
  }
}
