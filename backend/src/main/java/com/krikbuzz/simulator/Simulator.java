package com.krikbuzz.simulator;

import com.krikbuzz.scoring.Cricket;
import com.krikbuzz.service.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Simulator {
  private final MatchService store;
  private final String owner = UUID.randomUUID().toString();

  public Simulator(MatchService s) {
    store = s;
  }

  @Transactional
  public Object tick(String id, boolean manual) {
    var m = store.lock(id);
    var s = store.state(m);
    var db = store.db();
    if (!manual) {
      var lease =
          db.queryForMap("select owner,lease_until from simulator_leases where match_id=?", id);
      var until =
          db.queryForObject(
              "select case when lease_until>CURRENT_TIMESTAMP then 1 else 0 end from"
                  + " simulator_leases where match_id=?",
              Integer.class,
              id);
      if (until == 1 && !owner.equals(lease.get("owner"))) return Map.of("leader", false);
      db.update(
          "update simulator_leases set owner=?,lease_until=? where match_id=?",
          owner,
          OffsetDateTime.now().plusSeconds(8),
          id);
    }
    if (s.active().complete) {
      if (s.current == 1) {
        s.current = 2;
        s.innings.add(Cricket.innings(2, s.innings.getFirst().runs + 1));
        store.saveInnings(s, s.active());
      } else {
        var next = new Cricket.State();
        next.cycle = s.cycle + 1;
        next.cycleId = "demo-" + next.cycle;
        s = next;
        store.cycle(s);
        store.emit(id, Map.of("type", "match_reset", "cycleId", s.cycleId));
      }
    }
    var i = s.active();
    boolean first = !i.started;
    int over = i.legal / 6 + 1;
    if (first)
      store.emit(
          id,
          Map.of(
              "type",
              "prediction_locked",
              "innings",
              i.number,
              "over",
              over,
              "cycleId",
              s.cycleId));
    var event = Cricket.apply(s, Cricket.random(ThreadLocalRandom.current()));
    if (i.complete && s.current == 2)
      s.result =
          i.runs >= i.target
              ? "Australia won by " + (10 - i.wickets) + " wickets"
              : i.runs == i.target - 1
                  ? "Match tied"
                  : "India won by " + (i.target - 1 - i.runs) + " runs";
    event.put("type", "ball");
    event.put("matchId", id);
    event.put("cycleId", s.cycleId);
    event.put("seq", ++m.lastSequence);
    event.put("timestamp", Instant.now().toString());
    String commentary =
        event.get("batsman")
            + ": "
            + event.get("event")
            + ", "
            + event.get("totalRuns")
            + " run(s).";
    event.put("commentary", commentary);
    event.put("commentaryStatus", "PENDING");
    event.put("state", s);
    String bat =
        (i.number == 1 ? "IND" : "AUS")
            + "-"
            + (i.batting.stream().map(x -> x.name).toList().indexOf(event.get("batsman")));
    String bowl =
        (i.number == 1 ? "AUS" : "IND")
            + "-"
            + (i.number == 1 ? Cricket.AUSTRALIA : Cricket.INDIA).indexOf(event.get("bowler"));
    db.update(
        "insert into"
            + " balls(id,match_id,match_cycle_id,innings_number,seq,over_number,delivery_number,batsman_id,bowler_id,batter_runs,extras,total_runs,extra_type,is_legal,is_wicket,wicket_type,dismissed_player_id,event_type,score_snapshot,payload,commentary,commentary_status)"
            + " values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        UUID.randomUUID().toString(),
        id,
        s.cycleId,
        i.number,
        m.lastSequence,
        event.get("over"),
        event.get("ball"),
        bat,
        bowl,
        event.get("batterRuns"),
        event.get("extras"),
        event.get("totalRuns"),
        event.get("extraType"),
        event.get("isLegal"),
        event.get("isWicket"),
        event.get("isWicket").equals(true) ? "BOWLED" : null,
        event.get("isWicket").equals(true) ? bat : null,
        event.get("event"),
        store.json().write(event.get("score")),
        store.json().write(event),
        commentary,
        "PENDING");
    store.emit(id, event);
    if ((boolean) event.get("isWicket")) {
      var subs = db.queryForList("select id from push_subscriptions where match_id=?", id);
      for (var sub : subs) {
        var payload =
            Map.of(
                "title",
                "Wicket! " + event.get("batsman"),
                "body",
                "Score " + i.runs + "/" + i.wickets + " · " + Cricket.overs(i.legal) + " overs",
                "tag",
                id + "-" + m.lastSequence,
                "url",
                "/matches/" + id);
        db.update(
            "insert into push_jobs(id,subscription_id,match_id,seq,payload,status) values"
                + " (?,?,?,?,?,'PENDING')",
            UUID.randomUUID().toString(),
            sub.get("id"),
            id,
            m.lastSequence,
            store.json().write(payload));
      }
    }
    db.update(
        "insert into ai_jobs(id,match_id,seq,status) values (?,?,?,'PENDING')",
        UUID.randomUUID().toString(),
        id,
        m.lastSequence);
    if ((boolean) event.get("overComplete") || i.complete) {
      int runs =
          db.queryForObject(
              "select coalesce(sum(total_runs),0) from balls where match_cycle_id=? and"
                  + " innings_number=? and over_number=?",
              Integer.class,
              s.cycleId,
              i.number,
              over);
      var ps =
          db.queryForList(
              "select id,bucket,user_id from predictions where match_cycle_id=? and"
                  + " innings_number=? and over_number=? and status='PENDING'",
              s.cycleId,
              i.number,
              over);
      for (var p : ps) {
        int points = Cricket.points((String) p.get("bucket"), runs);
        db.update(
            "update predictions set"
                + " actual_runs=?,actual_bucket=?,points=?,status='SETTLED',settled_at=CURRENT_TIMESTAMP"
                + " where id=? and status='PENDING'",
            runs,
            Cricket.bucketName(runs),
            points,
            p.get("id"));
        store.emit(
            id,
            Map.of(
                "type",
                "prediction_result",
                "userId",
                p.get("user_id"),
                "points",
                points,
                "over",
                over,
                "innings",
                i.number));
      }
      store.emit(id, Map.of("type", "leaderboard", "entries", store.leaderboard(id)));
    }
    store.saveInnings(s, i);
    if (i.complete) {
      var top = i.batting.stream().max(Comparator.comparingInt(x -> x.runs)).orElseThrow();
      var best = i.bowling.stream().max(Comparator.comparingInt(x -> x.wickets)).orElseThrow();
      var highlights =
          List.of(
              "Innings "
                  + i.number
                  + ": "
                  + i.runs
                  + "/"
                  + i.wickets
                  + " in "
                  + Cricket.overs(i.legal)
                  + " overs.",
              top.name + " led the batting with " + top.runs + " runs.",
              best.name + " took " + best.wickets + " wickets.");
      db.update(
          "insert into innings_summaries(id,match_cycle_id,innings_number,highlights,status) values"
              + " (?,?,?,?,?)",
          s.cycleId + "-" + i.number,
          s.cycleId,
          i.number,
          store.json().write(highlights),
          "PENDING");
      if (s.current == 2) {
        s.result =
            i.runs >= i.target
                ? "Australia won by " + (10 - i.wickets) + " wickets"
                : i.runs == i.target - 1
                    ? "Match tied"
                    : "India won by " + (i.target - 1 - i.runs) + " runs";
        db.update(
            "update match_cycles set status='COMPLETE',result=?,completed_at=CURRENT_TIMESTAMP"
                + " where id=?",
            s.result,
            s.cycleId);
      }
    }
    m.currentCycleId = s.cycleId;
    m.state = store.json().write(s);
    m.updatedAt = Instant.now();
    store.matches().saveAndFlush(m);
    return event;
  }
}
