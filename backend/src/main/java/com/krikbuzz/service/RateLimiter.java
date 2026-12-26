package com.krikbuzz.service;

import com.krikbuzz.exception.Problem;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class RateLimiter {
  private final StringRedisTemplate redis;

  @Value("${app.redis-enabled}")
  boolean enabled;

  private final Map<String, ArrayDeque<Long>> windows = new ConcurrentHashMap<>();

  public RateLimiter(StringRedisTemplate r) {
    redis = r;
  }

  private static final String LUA =
      "local t=redis.call('TIME');local"
          + " now=t[1]*1000+math.floor(t[2]/1000);redis.call('ZREMRANGEBYSCORE',KEYS[1],'-inf',now-tonumber(ARGV[1]));local"
          + " n=redis.call('ZCARD',KEYS[1]);if n>=tonumber(ARGV[2]) then return 0"
          + " end;redis.call('ZADD',KEYS[1],now,ARGV[3]);redis.call('PEXPIRE',KEYS[1],ARGV[1]);return"
          + " 1";

  public void check(String key, int max, long millis) {
    if (enabled) {
      try {
        Long allowed =
            redis.execute(
                new DefaultRedisScript<>(LUA, Long.class),
                List.of("limit:" + key),
                "" + millis,
                "" + max,
                UUID.randomUUID().toString());
        if (allowed == null || allowed == 0)
          throw new Problem(429, "Too many attempts. Please try again shortly.");
        return;
      } catch (Problem p) {
        throw p;
      } catch (Exception e) {
        throw new Problem(503, "Rate limiter temporarily unavailable");
      }
    }
    var q = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
    synchronized (q) {
      long now = System.currentTimeMillis();
      while (!q.isEmpty() && q.peekFirst() <= now - millis) q.removeFirst();
      if (q.size() >= max) throw new Problem(429, "Too many attempts. Please try again shortly.");
      q.addLast(now);
    }
  }

  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 60000)
  public void clean() {
    long cutoff = System.currentTimeMillis() - 60000;
    windows
        .entrySet()
        .removeIf(
            e -> {
              synchronized (e.getValue()) {
                return e.getValue().isEmpty() || e.getValue().peekLast() < cutoff;
              }
            });
  }
}
