package com.krikbuzz.ai;

import com.krikbuzz.service.*;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CommentaryWorker {
  private final MatchService store;
  private final Gemini gemini;
  private final ThreadPoolExecutor pool =
      new ThreadPoolExecutor(
          2,
          2,
          0,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(32),
          new ThreadPoolExecutor.AbortPolicy());

  public CommentaryWorker(MatchService s, Gemini g) {
    store = s;
    gemini = g;
  }

  @Scheduled(fixedDelay = 1500, initialDelay = 5000)
  public void run() {
    if (!gemini.available()) {
      store
          .db()
          .update(
              "update balls set commentary_status='FALLBACK' where commentary_status='PENDING'");
      return;
    }
    for (var j :
        store
            .db()
            .queryForList(
                "select * from ai_jobs where status in ('PENDING','RETRY') and"
                    + " retry_at<=CURRENT_TIMESTAMP order by seq limit 8")) {
      if (store
              .db()
              .update(
                  "update ai_jobs set status='RUNNING',retry_at=? where id=? and status in"
                      + " ('PENDING','RETRY')",
                  OffsetDateTime.now().plusSeconds(180),
                  j.get("id"))
          == 0) continue;
      try {
        pool.execute(() -> process(j));
      } catch (RejectedExecutionException e) {
        store.db().update("update ai_jobs set status='RETRY' where id=?", j.get("id"));
        break;
      }
    }
  }

  private void process(Map<String, Object> job) {
    try {
      var ball =
          store
              .balls(
                  (String) job.get("match_id"),
                  ((Number) job.get("seq")).longValue() - 1,
                  ((Number) job.get("seq")).longValue())
              .getFirst();
      var facts = new LinkedHashMap<>(ball);
      facts.remove("state");
      facts.remove("commentary");
      var choices = Grounding.commentaryChoices(facts);
      var result =
          gemini.generate(
              "You are a professional cricket commentator. Return {\"commentary\":\"one"
                  + " sentence\"}. Use exactly one of the supplied verified sentences verbatim;"
                  + " select the most fitting, engaging line. Do not add any facts.",
              Map.of("delivery", facts, "verifiedSentences", choices));
      String text = Grounding.validated(result.get("commentary"), choices);
      new org.springframework.transaction.support.TransactionTemplate(
              new org.springframework.jdbc.datasource.DataSourceTransactionManager(
                  Objects.requireNonNull(store.db().getDataSource())))
          .executeWithoutResult(
              t -> {
                store
                    .db()
                    .update(
                        "update balls set commentary=?,commentary_status='AI' where match_id=? and"
                            + " seq=?",
                        text,
                        job.get("match_id"),
                        job.get("seq"));
                store.db().update("update ai_jobs set status='DONE' where id=?", job.get("id"));
                store.emit(
                    (String) job.get("match_id"),
                    Map.of(
                        "type",
                        "commentary",
                        "seq",
                        job.get("seq"),
                        "commentary",
                        text,
                        "commentaryStatus",
                        "AI"));
              });
    } catch (Exception e) {
      int attempts = ((Number) job.get("attempts")).intValue() + 1;
      store
          .db()
          .update(
              "update ai_jobs set status=?,attempts=?,retry_at=? where id=?",
              attempts >= 4 ? "FAILED" : "RETRY",
              attempts,
              OffsetDateTime.now().plusSeconds((long) Math.pow(2, attempts) * 3),
              job.get("id"));
      store
          .db()
          .update(
              "update balls set commentary_status='FALLBACK' where match_id=? and seq=?",
              job.get("match_id"),
              job.get("seq"));
    }
  }

  @Scheduled(fixedDelay = 30000)
  public void recover() {
    store
        .db()
        .update(
            "update ai_jobs set status='RETRY' where status='RUNNING' and"
                + " retry_at<CURRENT_TIMESTAMP");
  }

  @jakarta.annotation.PreDestroy
  public void stop() {
    pool.shutdownNow();
  }

  public int queued() {
    return pool.getQueue().size();
  }
}
