package com.krikbuzz.service;

import com.krikbuzz.exception.Problem;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import nl.martijndwars.webpush.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class PushNotifications {
  private final MatchService store;

  @Value("${app.vapid-public}")
  String publicKey;

  @Value("${app.vapid-private}")
  String privateKey;

  @Value("${app.vapid-subject}")
  String subject;

  private final ThreadPoolExecutor workers =
      new ThreadPoolExecutor(
          2,
          2,
          0,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(32),
          new ThreadPoolExecutor.AbortPolicy());

  public PushNotifications(MatchService s) {
    store = s;
    java.security.Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());
  }

  public boolean available() {
    return !publicKey.isBlank() && !privateKey.isBlank() && !subject.isBlank();
  }

  public Object config() {
    return Map.of("available", available(), "publicKey", publicKey);
  }

  public Object subscribe(String id, String user, String endpoint, String p256dh, String auth) {
    store.get(id);
    if (!available()) throw new Problem(503, "Push notifications are not configured");
    URI uri;
    try {
      uri = URI.create(endpoint);
    } catch (Exception e) {
      throw new Problem(400, "Invalid push endpoint");
    }
    String host = uri.getHost();
    if (!"https".equals(uri.getScheme())
        || uri.getUserInfo() != null
        || (uri.getPort() != -1 && uri.getPort() != 443)
        || host == null
        || !(host.equals("fcm.googleapis.com")
            || host.equals("updates.push.services.mozilla.com")
            || host.endsWith(".push.services.mozilla.com")
            || host.equals("web.push.apple.com")
            || host.endsWith(".notify.windows.com")))
      throw new Problem(400, "Unsupported push endpoint");
    try {
      new Notification(endpoint, p256dh, auth, "validation");
      String hash =
          HexFormat.of()
              .formatHex(
                  java.security.MessageDigest.getInstance("SHA-256")
                      .digest(endpoint.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
      var existing =
          store
              .db()
              .queryForList(
                  "select id,user_id from push_subscriptions where endpoint_hash=?", hash);
      if (!existing.isEmpty()) {
        if (!user.equals(existing.getFirst().get("user_id")))
          throw new Problem(409, "Subscription already registered");
        return Map.of("subscribed", true);
      }
      store
          .db()
          .update(
              "insert into push_subscriptions(id,user_id,match_id,endpoint,keys_json,endpoint_hash)"
                  + " values (?,?,?,?,?,?)",
              UUID.randomUUID().toString(),
              user,
              id,
              endpoint,
              store.json().write(Map.of("p256dh", p256dh, "auth", auth)),
              hash);
      return Map.of("subscribed", true);
    } catch (Problem p) {
      throw p;
    } catch (Exception e) {
      throw new Problem(400, "Invalid push subscription keys");
    }
  }

  @Scheduled(fixedDelay = 1500)
  public void dispatch() {
    if (!available()) return;
    for (var row :
        store
            .db()
            .queryForList(
                "select j.*,s.endpoint,s.keys_json from push_jobs j join push_subscriptions s on"
                    + " s.id=j.subscription_id where j.status='PENDING' limit 10")) {
      if (store
              .db()
              .update(
                  "update push_jobs set status='SENDING' where id=? and status='PENDING'",
                  row.get("id"))
          == 0) continue;
      try {
        workers.execute(() -> send(row));
      } catch (RejectedExecutionException e) {
        store.db().update("update push_jobs set status='PENDING' where id=?", row.get("id"));
        break;
      }
    }
  }

  private void send(Map<String, Object> row) {
    try {
      var keys = store.json().object((String) row.get("keys_json"));
      var service = new PushService(publicKey, privateKey, subject);
      var notification =
          new Notification(
              (String) row.get("endpoint"),
              (String) keys.get("p256dh"),
              (String) keys.get("auth"),
              (String) row.get("payload"));
      var result = service.sendAsync(notification).get(8, TimeUnit.SECONDS);
      int code = result.getStatusLine().getStatusCode();
      if (code == 404 || code == 410)
        store.db().update("delete from push_subscriptions where id=?", row.get("subscription_id"));
      else
        store
            .db()
            .update(
                "update push_jobs set status=? where id=?",
                code >= 200 && code < 300 ? "DONE" : "FAILED",
                row.get("id"));
    } catch (Exception e) {
      store.db().update("update push_jobs set status='FAILED' where id=?", row.get("id"));
    }
  }

  @jakarta.annotation.PreDestroy
  public void stop() {
    workers.shutdownNow();
  }
}
