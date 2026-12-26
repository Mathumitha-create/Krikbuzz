package com.krikbuzz.service;

import com.krikbuzz.entity.Match;
import com.krikbuzz.exception.Problem;
import com.krikbuzz.repository.Matches;
import com.krikbuzz.scoring.Cricket;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MatchService {
  private final Matches matches;
  private final JdbcTemplate db;
  private final Json json;

  public MatchService(Matches m, JdbcTemplate d, Json j) {
    matches = m;
    db = d;
    json = j;
  }

  public JdbcTemplate db() {
    return db;
  }

  public Json json() {
    return json;
  }

  public Matches matches() {
    return matches;
  }

  public Match get(String id) {
    return matches.findById(id).orElseThrow(() -> new Problem(404, "Match not found"));
  }

  public Match lock(String id) {
    return matches.locked(id).orElseThrow(() -> new Problem(404, "Match not found"));
  }

  public Cricket.State state(Match m) {
    return json.read(m.state, Cricket.State.class);
  }

  public Map<String, Object> view(Match m) {
    var s = state(m);
    return Map.of(
        "id",
        m.id,
        "name",
        m.name,
        "status",
        m.status,
        "seq",
        m.lastSequence,
        "state",
        s,
        "score",
        Cricket.score(s.active()),
        "aiAvailable",
        false);
  }

  public List<Map<String, Object>> balls(String id, long since, long until) {
    get(id);
    return db.query(
        "select payload,commentary,commentary_status from balls where match_id=? and seq>? and"
            + " seq<=? order by seq",
        (r, n) -> {
          var p = json.object(r.getString(1));
          p.put("commentary", r.getString(2));
          p.put("commentaryStatus", r.getString(3));
          return p;
        },
        id,
        since,
        until);
  }

  public void emit(String id, Object event) {
    db.update("insert into outbox_events(match_id,payload) values (?,?)", id, json.write(event));
  }

  @Transactional
  public void initialize() {
    db.queryForObject("select id from initialization_lock where id=1 for update", Integer.class);
    if (!matches.existsById("demo")) {
      db.update(
          "insert into teams values ('IND','India','IND','IN'),('AUS','Australia','AUS','AU')");
      for (String team : List.of("IND", "AUS")) {
        var names = team.equals("IND") ? Cricket.INDIA : Cricket.AUSTRALIA;
        for (int n = 0; n < 11; n++)
          db.update(
              "insert into players values (?,?,?,?,?)",
              team + "-" + n,
              team,
              names.get(n),
              n < 5 ? "BATTER" : n < 8 ? "ALL_ROUNDER" : "BOWLER",
              n + 1);
      }
      var s = new Cricket.State();
      var m = new Match();
      m.id = "demo";
      m.name = "India vs Australia";
      m.status = "LIVE";
      m.currentCycleId = s.cycleId;
      m.state = json.write(s);
      matches.saveAndFlush(m);
      cycle(s);
      db.update("insert into simulator_leases values ('demo',NULL,CURRENT_TIMESTAMP)");
    }
  }

  public void cycle(Cricket.State s) {
    db.update(
        "insert into match_cycles(id,match_id,cycle_number,team_a_id,team_b_id,status) values"
            + " (?,'demo',?,'IND','AUS','LIVE')",
        s.cycleId,
        s.cycle);
    saveInnings(s, s.active());
  }

  public void saveInnings(Cricket.State s, Cricket.Innings i) {
    for (var bat : i.batting) {
      String player = (i.number == 1 ? "IND" : "AUS") + "-" + i.batting.indexOf(bat);
      savePlayer(s, i, player, bat);
    }
    for (var bowl : i.bowling) {
      String player =
          (i.number == 1 ? "AUS" : "IND")
              + "-"
              + (i.number == 1 ? Cricket.AUSTRALIA : Cricket.INDIA).indexOf(bowl.name);
      savePlayer(s, i, player, bowl);
    }
    String id = s.cycleId + "-" + i.number;
    int count =
        db.update(
            "update innings set runs=?,wickets=?,legal_deliveries=?,extras=?,target=?,status=?"
                + " where id=?",
            i.runs,
            i.wickets,
            i.legal,
            i.extras,
            i.target,
            i.complete ? "COMPLETE" : "LIVE",
            id);
    if (count == 0)
      db.update(
          "insert into"
              + " innings(id,match_cycle_id,innings_number,batting_team_id,bowling_team_id,runs,wickets,legal_deliveries,extras,target,status)"
              + " values (?,?,?,?,?,?,?,?,?,?,?)",
          id,
          s.cycleId,
          i.number,
          i.number == 1 ? "IND" : "AUS",
          i.number == 1 ? "AUS" : "IND",
          i.runs,
          i.wickets,
          i.legal,
          i.extras,
          i.target,
          i.complete ? "COMPLETE" : "LIVE");
  }

  private void savePlayer(Cricket.State s, Cricket.Innings i, String player, Object stats) {
    String id = s.cycleId + "-" + i.number + "-" + player;
    String data = json.write(stats);
    if (db.update("update player_stats set stats=? where id=?", data, id) == 0)
      db.update(
          "insert into player_stats(id,match_cycle_id,innings_number,player_id,stats) values"
              + " (?,?,?,?,?)",
          id,
          s.cycleId,
          i.number,
          player,
          data);
  }

  public List<Map<String, Object>> leaderboard(String id) {
    get(id);
    return db.queryForList(
        "select u.id,u.name,sum(p.points) as points,count(*) as predictions from predictions p join"
            + " users u on u.id=p.user_id where p.match_id=? and p.status='SETTLED' group by"
            + " u.id,u.name order by points desc,u.name asc,u.id asc",
        id);
  }

  public List<Map<String, Object>> chat(String id) {
    get(id);
    return db.queryForList(
        "select c.id,c.text,c.created_at,u.name from chat_messages c join users u on c.user_id=u.id"
            + " where c.match_id=? order by c.created_at desc limit 100",
        id);
  }
}
