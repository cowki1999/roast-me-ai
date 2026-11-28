package jp.roastme.shared;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Runs a command at most once per Idempotency-Key (kept 24 hours). A replay
 * returns the ids the first run produced; callers render the current view of
 * them, so later deletion or suppression shows through.
 */
@Component
public class Idempotency {

  public record Ids(UUID goal, UUID progress, UUID roast) {}

  public record Outcome(Ids ids, int status) {}

  private final JdbcTemplate db;
  private final Clock clock;

  public Idempotency(JdbcTemplate db, Clock clock) {
    this.db = db;
    this.clock = clock;
  }

  /** Must be called while holding {@link Owner#lock}. */
  public Outcome run(
    String key,
    String signature,
    int status,
    Supplier<Ids> command
  ) {
    if (
      key == null || key.isBlank() || key.length() > 128
    ) throw new ApiException(
      400,
      "VALIDATION_ERROR",
      "Idempotency-Keyが必要です。"
    );
    db.update(
      "DELETE FROM idempotency_keys WHERE user_id=? AND created_at < ?",
      Owner.ID,
      Timestamp.from(clock.instant().minus(Duration.ofHours(24)))
    );
    String hash = sha256(signature);
    var rows = db.queryForList(
      "SELECT * FROM idempotency_keys WHERE user_id=? AND key=?",
      Owner.ID,
      key
    );
    if (!rows.isEmpty()) {
      var r = rows.get(0);
      if (!hash.equals(r.get("request_hash"))) throw new ApiException(
        409,
        "IDEMPOTENCY_CONFLICT",
        "同じキーで異なる操作はできません。"
      );
      return new Outcome(
        new Ids(
          (UUID) r.get("goal_id"),
          (UUID) r.get("progress_id"),
          (UUID) r.get("roast_id")
        ),
        ((Number) r.get("status_code")).intValue()
      );
    }
    Ids ids = command.get();
    db.update(
      "INSERT INTO idempotency_keys(user_id,key,request_hash,goal_id,progress_id,roast_id,status_code,created_at) VALUES (?,?,?,?,?,?,?,?)",
      Owner.ID,
      key,
      hash,
      ids.goal(),
      ids.progress(),
      ids.roast(),
      status,
      Timestamp.from(clock.instant())
    );
    return new Outcome(ids, status);
  }

  private static String sha256(String content) {
    try {
      return HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(
          content.getBytes(StandardCharsets.UTF_8)
        )
      );
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
