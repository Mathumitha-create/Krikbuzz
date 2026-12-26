package com.krikbuzz.service;

import com.krikbuzz.exception.Problem;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Predictions {
  private final MatchService store;

  public Predictions(MatchService s) {
    store = s;
  }

  @Transactional
  public Object submit(String id, String user, int innings, int over, String bucket) {
    var m = store.lock(id);
    var s = store.state(m);
    var i = s.active();
    if (!List.of("0-5", "6-10", "11+").contains(bucket))
      throw new Problem(400, "Invalid prediction bucket");
    int next = i.legal / 6 + 1 + (i.started ? 1 : 0);
    if (i.complete || innings != i.number || over != next || over > 20)
      throw new Problem(409, "Prediction locked or invalid upcoming over");
    String uuid = UUID.randomUUID().toString();
    store
        .db()
        .update(
            "insert into"
                + " predictions(id,user_id,match_id,match_cycle_id,innings_number,over_number,bucket,status)"
                + " values (?,?,?,?,?,?,?,'PENDING')",
            uuid,
            user,
            id,
            s.cycleId,
            innings,
            over,
            bucket);
    return Map.of("id", uuid, "status", "PENDING", "over", over, "bucket", bucket);
  }

  public Object mine(String id, String user) {
    store.get(id);
    return store
        .db()
        .queryForList(
            "select * from predictions where match_id=? and user_id=? order by created_at desc",
            id,
            user);
  }
}
