package com.krikbuzz.service;

import com.krikbuzz.exception.Problem;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoogleOAuthStore {
  private static final SecureRandom RANDOM = new SecureRandom();
  private final JdbcTemplate db;

  public GoogleOAuthStore(JdbcTemplate db) { this.db = db; }

  public record Start(String state, String browser, String nonce, String googleVerifier) {}
  public record Flow(String stateHash, String nonce, String googleVerifier,
                     String frontendFlow, String mode) {}

  public Start begin(String challenge, String frontendFlow, String mode) {
    if (!tokenFormat(challenge) || !tokenFormat(frontendFlow)
        || !Set.of("popup", "redirect").contains(mode))
      throw new Problem(400, "Invalid Google sign-in request.");
    var start = new Start(randomToken(), randomToken(), randomToken(), randomToken());
    db.update("insert into google_oauth_flows(state_hash,browser_hash,oidc_nonce,google_verifier,"
        + "frontend_challenge,frontend_flow,mode,expires_at) values (?,?,?,?,?,?,?,?)",
        hash(start.state()), hash(start.browser()), start.nonce(), start.googleVerifier(),
        challenge, frontendFlow, mode, OffsetDateTime.now().plusMinutes(5));
    return start;
  }

  @Transactional
  public Flow claimCallback(String state, String browser) {
    if (!tokenFormat(state) || !tokenFormat(browser)) throw invalid();
    String stateHash = hash(state);
    int claimed = db.update("update google_oauth_flows set callback_used=true where state_hash=?"
        + " and browser_hash=? and callback_used=false and expires_at>CURRENT_TIMESTAMP",
        stateHash, hash(browser));
    if (claimed != 1) throw invalid();
    return db.queryForObject("select * from google_oauth_flows where state_hash=?",
        (row, n) -> new Flow(stateHash, row.getString("oidc_nonce"),
            row.getString("google_verifier"), row.getString("frontend_flow"), row.getString("mode")), stateHash);
  }

  public String finish(Flow flow, String userId) {
    String ticket = randomToken();
    int updated = db.update("update google_oauth_flows set handoff_hash=?,user_id=?,expires_at=?"
        + " where state_hash=? and callback_used=true and handoff_hash is null"
        + " and expires_at>CURRENT_TIMESTAMP", hash(ticket), userId,
        OffsetDateTime.now().plusSeconds(60), flow.stateHash());
    if (updated != 1) throw invalid();
    return ticket;
  }

  @Transactional
  public String redeem(String ticket, String verifier) {
    if (!tokenFormat(ticket) || !tokenFormat(verifier)) throw invalid();
    var rows = db.queryForList("select state_hash,frontend_challenge,user_id from google_oauth_flows"
        + " where handoff_hash=? and consumed=false and expires_at>CURRENT_TIMESTAMP", hash(ticket));
    if (rows.size() != 1) throw invalid();
    var row = rows.getFirst();
    if (!MessageDigest.isEqual(challenge(verifier).getBytes(StandardCharsets.US_ASCII),
        ((String) row.get("frontend_challenge")).getBytes(StandardCharsets.US_ASCII))) throw invalid();
    int claimed = db.update("update google_oauth_flows set consumed=true where state_hash=?"
        + " and consumed=false and expires_at>CURRENT_TIMESTAMP", row.get("state_hash"));
    if (claimed != 1 || row.get("user_id") == null) throw invalid();
    return (String) row.get("user_id");
  }

  @Scheduled(fixedDelay = 60000)
  public void clean() { db.update("delete from google_oauth_flows where expires_at<CURRENT_TIMESTAMP"); }

  public static boolean tokenFormat(String value) {
    return value != null && value.matches("[A-Za-z0-9_-]{43}");
  }
  public static String randomToken() {
    byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
  public static String challenge(String value) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(digest(value));
  }
  private static String hash(String value) { return HexFormat.of().formatHex(digest(value)); }
  private static byte[] digest(String value) {
    try { return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)); }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }
  private static Problem invalid() { return new Problem(400, "Google sign-in expired or could not be verified. Please try again."); }
}
