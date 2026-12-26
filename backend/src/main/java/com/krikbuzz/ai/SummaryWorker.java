package com.krikbuzz.ai;

import com.krikbuzz.service.*;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class SummaryWorker {
  private final MatchService store;
  private final Gemini gemini;
  private final TransactionTemplate tx;
  private final ExecutorService worker = Executors.newFixedThreadPool(1);
  private final java.util.concurrent.atomic.AtomicBoolean running =
      new java.util.concurrent.atomic.AtomicBoolean();

  public SummaryWorker(MatchService s, Gemini g, PlatformTransactionManager t) {
    store = s;
    gemini = g;
    tx = new TransactionTemplate(t);
  }

  @Scheduled(fixedDelay = 2000)
  public void dispatch() {
    if (!running.compareAndSet(false, true)) return;
    worker.submit(
        () -> {
          try {
            for (var row :
                store
                    .db()
                    .queryForList(
                        "select * from innings_summaries where status in ('PENDING','RETRY') and"
                            + " retry_at<=CURRENT_TIMESTAMP order by id limit 5")) {
              if (store
                      .db()
                      .update(
                          "update innings_summaries set status='PROCESSING',retry_at=? where id=?"
                              + " and status in ('PENDING','RETRY')",
                          OffsetDateTime.now().plusSeconds(30),
                          row.get("id"))
                  == 0) continue;
              try {
                List<?> facts = store.json().read((String) row.get("highlights"), List.class);
                Object highlights = facts;
                String source = "VERIFIED_TEMPLATE";
                if (gemini.available()) {
                  var result =
                      gemini.generate(
                          "Return {\"highlights\":[exactly three strings]}. Use the three supplied"
                              + " verified highlights exactly, reordering for importance is"
                              + " allowed. Add no other claims.",
                          Map.of("verifiedHighlights", facts));
                  if (!(result.get("highlights") instanceof List<?> generated)
                      || generated.size() != 3
                      || !new HashSet<>(generated).equals(new HashSet<>(facts)))
                    throw new IllegalArgumentException("Unverified summary");
                  highlights = generated;
                  source = "AI";
                }
                final Object output = highlights;
                final String status = source;
                tx.executeWithoutResult(
                    t -> {
                      store
                          .db()
                          .update(
                              "update innings_summaries set highlights=?,status=? where id=?",
                              store.json().write(output),
                              status,
                              row.get("id"));
                      store.emit(
                          "demo",
                          Map.of(
                              "type",
                              "innings_summary",
                              "cycleId",
                              row.get("match_cycle_id"),
                              "innings",
                              row.get("innings_number"),
                              "highlights",
                              output,
                              "source",
                              status));
                    });
              } catch (Exception e) {
                int attempts = ((Number) row.get("attempts")).intValue() + 1;
                store
                    .db()
                    .update(
                        "update innings_summaries set attempts=?,status=?,retry_at=? where id=?",
                        attempts,
                        attempts >= 4 ? "FAILED" : "RETRY",
                        OffsetDateTime.now().plusSeconds(10L * attempts),
                        row.get("id"));
              }
            }
          } finally {
            running.set(false);
          }
        });
  }

  @Scheduled(fixedDelay = 30000)
  public void recover() {
    store
        .db()
        .update(
            "update innings_summaries set status='RETRY' where status='PROCESSING' and"
                + " retry_at<CURRENT_TIMESTAMP");
  }

  @jakarta.annotation.PreDestroy
  public void stop() {
    worker.shutdownNow();
  }
}
