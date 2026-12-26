package com.krikbuzz.events;

import com.krikbuzz.service.*;
import com.krikbuzz.websocket.Hub;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EventBus {
  private final MatchService store;
  private final Hub hub;
  private final StringRedisTemplate redis;
  private RedisMessageListenerContainer listener;

  @Value("${app.redis-enabled}")
  boolean enabled;

  public volatile boolean redisHealthy = false;
  private long cursor = 0;
  private final Map<Long, Boolean> seen = Collections.synchronizedMap(new LinkedHashMap<>());

  public EventBus(MatchService s, Hub h, StringRedisTemplate r) {
    store = s;
    hub = h;
    redis = r;
  }

  @PostConstruct
  public void start() {
    cursor = store.db().queryForObject("select coalesce(max(id),0) from outbox_events", Long.class);
    if (enabled) {
      listener = new RedisMessageListenerContainer();
      listener.setConnectionFactory(Objects.requireNonNull(redis.getConnectionFactory()));
      listener.addMessageListener(
          (message, pattern) -> {
            try {
              var e = store.json().object(message.toString());
              deliver(e);
            } catch (Exception ignored) {
            }
          },
          new PatternTopic("krikbuzz:match:*"));
      listener.afterPropertiesSet();
      try {
        listener.start();
        redisHealthy = true;
      } catch (Exception e) {
        redisHealthy = false;
      }
    }
  }

  @Scheduled(fixedDelay = 100, initialDelay = 3000)
  public void publish() {
    for (var row :
        store
            .db()
            .queryForList(
                "select id,match_id,payload from outbox_events where published=false order by id"
                    + " limit 100")) {
      var e = store.json().object((String) row.get("payload"));
      e.put("matchId", row.get("match_id"));
      e.put("eventId", row.get("id"));
      if (enabled) {
        try {
          redis.convertAndSend("krikbuzz:match:" + row.get("match_id"), store.json().write(e));
          redisHealthy = true;
        } catch (Exception failure) {
          redisHealthy = false;
          deliver(e);
          break;
        }
      } else deliver(e);
      store.db().update("update outbox_events set published=true where id=?", row.get("id"));
    }
  }

  private void deliver(Map<String, Object> event) {
    if (event.get("eventId") instanceof Number n) {
      synchronized (seen) {
        if (seen.putIfAbsent(n.longValue(), true) != null) return;
        while (seen.size() > 8192) seen.remove(seen.keySet().iterator().next());
      }
    }
    hub.broadcast((String) event.get("matchId"), event);
  }

  @Scheduled(fixedDelay = 200, initialDelay = 3000)
  public void reconcile() {
    for (var row :
        store
            .db()
            .queryForList(
                "select id,match_id,payload from outbox_events where id>? order by id limit 500",
                cursor)) {
      var event = store.json().object((String) row.get("payload"));
      event.put("eventId", row.get("id"));
      event.put("matchId", row.get("match_id"));
      deliver(event);
      cursor = ((Number) row.get("id")).longValue();
    }
  }

  @PreDestroy
  public void stop() {
    if (listener != null) listener.stop();
  }
}
