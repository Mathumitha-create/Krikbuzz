package com.krikbuzz.websocket;

import com.krikbuzz.service.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class Hub extends TextWebSocketHandler {
  private final MatchService store;
  private final Map<String, Client> clients = new ConcurrentHashMap<>();

  public Hub(MatchService s) {
    store = s;
  }

  private class Client {
    final WebSocketSession session;
    final String matchId;
    final BlockingQueue<String> queue = new ArrayBlockingQueue<>(2048);
    long seq;
    boolean replaying = true;
    volatile long lastPong = System.currentTimeMillis();
    final java.util.concurrent.atomic.AtomicBoolean closed =
        new java.util.concurrent.atomic.AtomicBoolean();
    final List<Map<String, Object>> buffered = new ArrayList<>();

    Client(WebSocketSession s, String m, long n) {
      session = s;
      matchId = m;
      seq = n;
    }

    void offer(Map<String, Object> e) {
      if (closed.get()) return;
      if (!queue.offer(store.json().write(e))) close(CloseStatus.SESSION_NOT_RELIABLE);
    }

    synchronized void accept(Map<String, Object> e) {
      if (replaying) {
        if (buffered.size() >= 2048) {
          close(CloseStatus.SESSION_NOT_RELIABLE);
          return;
        }
        buffered.add(e);
        return;
      }
      deliver(e);
    }

    void deliver(Map<String, Object> e) {
      if ("ball".equals(e.get("type"))) {
        long n = ((Number) e.get("seq")).longValue();
        if (n <= seq) return;
        if (n > seq + 1) {
          for (var b : store.balls(matchId, seq, n - 1)) {
            offer(b);
            seq = ((Number) b.get("seq")).longValue();
          }
        }
        if (n != seq + 1) {
          close(CloseStatus.SESSION_NOT_RELIABLE);
          return;
        }
        offer(e);
        seq = n;
      } else offer(e);
    }

    void close(CloseStatus status) {
      if (!closed.compareAndSet(false, true)) return;
      clients.remove(session.getId());
      Thread.startVirtualThread(
          () -> {
            try {
              session.close(status);
            } catch (Exception ignored) {
            }
          });
    }

    void write() {
      try {
        while (session.isOpen() && !closed.get()) {
          var msg = queue.poll(10, TimeUnit.SECONDS);
          if (msg != null) session.sendMessage(new TextMessage(msg));
          else session.sendMessage(new PingMessage());
        }
      } catch (Exception e) {
        close(CloseStatus.SERVER_ERROR);
      }
    }
  }

  @Override
  public void afterConnectionEstablished(WebSocketSession session) {
    try {
      var q = UriComponentsBuilder.fromUri(session.getUri()).build().getQueryParams();
      String match = q.getFirst("matchId");
      long since = Long.parseLong(Optional.ofNullable(q.getFirst("since")).orElse("0"));
      if (since < 0) throw new IllegalArgumentException();
      store.get(match);
      var c = new Client(session, match, since);
      clients.put(session.getId(), c);
      Thread.startVirtualThread(c::write);
      Thread.startVirtualThread(
          () -> {
            try {
              long high = store.get(match).lastSequence;
              if (since > high) {
                c.close(CloseStatus.POLICY_VIOLATION);
                return;
              }
              for (var b : store.balls(match, since, high)) {
                while (!c.closed.get()
                    && c.session.isOpen()
                    && !c.queue.offer(store.json().write(b), 1, TimeUnit.SECONDS)) {}
                c.seq = ((Number) b.get("seq")).longValue();
              }
              synchronized (c) {
                c.buffered.sort(
                    Comparator.comparingLong(
                        e ->
                            "ball".equals(e.get("type"))
                                ? ((Number) e.get("seq")).longValue()
                                : Long.MAX_VALUE));
                c.replaying = false;
                for (var e : c.buffered) c.deliver(e);
                c.buffered.clear();
              }
            } catch (Exception e) {
              c.close(CloseStatus.SERVER_ERROR);
            }
          });
    } catch (Exception e) {
      try {
        session.close(CloseStatus.BAD_DATA);
      } catch (Exception ignored) {
      }
    }
  }

  public void broadcast(String id, Map<String, Object> event) {
    for (var c : clients.values()) if (c.matchId.equals(id)) c.accept(event);
  }

  @Override
  protected void handlePongMessage(WebSocketSession s, PongMessage p) {
    var c = clients.get(s.getId());
    if (c != null) c.lastPong = System.currentTimeMillis();
  }

  @Override
  protected void handleTextMessage(WebSocketSession s, TextMessage p) {
    var c = clients.get(s.getId());
    if (c != null && p.getPayload().equals("pong")) c.lastPong = System.currentTimeMillis();
  }

  @Override
  public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
    clients.remove(s.getId());
  }

  @Scheduled(fixedDelay = 1000)
  public void reconcile() {
    var groups = new HashMap<String, List<Client>>();
    for (var c : clients.values()) groups.computeIfAbsent(c.matchId, k -> new ArrayList<>()).add(c);
    for (var entry : groups.entrySet()) {
      long low = Long.MAX_VALUE;
      for (var c : entry.getValue()) {
        synchronized (c) {
          if (!c.replaying) low = Math.min(low, c.seq);
        }
      }
      if (low == Long.MAX_VALUE) continue;
      try {
        for (var b : store.balls(entry.getKey(), low, Long.MAX_VALUE))
          for (var c : entry.getValue()) c.accept(b);
      } catch (Exception e) {
        org.slf4j.LoggerFactory.getLogger(Hub.class).warn("Replay reconciliation delayed");
      }
    }
  }

  @Scheduled(fixedDelay = 15000)
  public void heartbeat() {
    for (var c : clients.values()) {
      if (System.currentTimeMillis() - c.lastPong > 60000)
        c.close(CloseStatus.SESSION_NOT_RELIABLE);
      else c.accept(Map.of("type", "heartbeat", "timestamp", java.time.Instant.now().toString()));
    }
  }

  public int count() {
    return clients.size();
  }
}
