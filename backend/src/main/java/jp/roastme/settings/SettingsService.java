package jp.roastme.settings;

import static jp.roastme.shared.Rows.m;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jp.roastme.shared.ApiException;
import jp.roastme.shared.Owner;
import jp.roastme.shared.Rows;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Intensity and the manual / safety pause of the owner. */
@Service
@Transactional
public class SettingsService {

  public record SettingsInput(String roastIntensity, Boolean paused) {}

  private final JdbcTemplate db;
  private final Clock clock;

  public SettingsService(JdbcTemplate db, Clock clock) {
    this.db = db;
    this.clock = clock;
  }

  private Map<String, Object> row() {
    return Rows.one(db, "SELECT * FROM user_settings WHERE user_id=?", Owner.ID);
  }

  public boolean paused() {
    var s = row();
    return (
      Boolean.TRUE.equals(s.get("manual_paused")) ||
      Boolean.TRUE.equals(s.get("auto_paused"))
    );
  }

  public String intensity() {
    return (String) row().get("roast_intensity");
  }

  /** Safety stop: only the owner can lift it, and only after 24 hours. */
  public void autoPause() {
    db.update(
      "UPDATE user_settings SET auto_paused=true,resume_allowed_at=?,revision=revision+1 WHERE user_id=?",
      Timestamp.from(clock.instant().plus(Duration.ofHours(24))),
      Owner.ID
    );
  }

  public Map<String, Object> me() {
    var s = row();
    return m(
      "roastIntensity",
      s.get("roast_intensity"),
      "paused",
      paused(),
      "settingsRevision",
      s.get("revision"),
      "safety",
      m(
        "manualPaused",
        s.get("manual_paused"),
        "autoPaused",
        s.get("auto_paused"),
        "resumeAllowedAt",
        s.get("resume_allowed_at")
      ),
      "persona",
      personas()
        .stream()
        .filter(p -> "rival".equals(p.get("id")))
        .findFirst()
        .orElseThrow()
    );
  }

  public List<Map<String, Object>> personas() {
    return db
      .queryForList(
        "SELECT p.id,p.name,p.description,v.id AS voice_id,v.name AS voice_name,v.credit_text FROM personas p JOIN voices v ON v.id=p.default_voice_id ORDER BY p.id"
      )
      .stream()
      .map(r ->
        m(
          "id",
          r.get("id"),
          "name",
          r.get("name"),
          "description",
          r.get("description"),
          "voice",
          m(
            "id",
            r.get("voice_id"),
            "name",
            r.get("voice_name"),
            "creditText",
            r.get("credit_text")
          )
        )
      )
      .toList();
  }

  /** The rival's display name, also given to the generator. */
  public String rivalName() {
    return db.queryForObject(
      "SELECT name FROM personas WHERE id='rival'",
      String.class
    );
  }

  public Map<String, Object> update(SettingsInput input) {
    Owner.lock(db);
    String level = Rows.allowed(
      input.roastIntensity(),
      Set.of("MILD", "NORMAL", "SAVAGE")
    );
    if (input.paused() == null) throw new ApiException(
      400,
      "VALIDATION_ERROR",
      "停止状態が必要です。"
    );
    var s = row();
    boolean auto = Boolean.TRUE.equals(s.get("auto_paused"));
    if (
      !input.paused() &&
      auto &&
      clock
        .instant()
        .isBefore(((Timestamp) s.get("resume_allowed_at")).toInstant())
    ) throw new ApiException(
      409,
      "SAFE_RESUME_TOO_EARLY",
      "安全停止から24時間後に再開できます。"
    );
    db.update(
      "UPDATE user_settings SET roast_intensity=?,manual_paused=?,auto_paused=?,revision=revision+1 WHERE user_id=?",
      level,
      input.paused(),
      input.paused() && auto,
      Owner.ID
    );
    return me();
  }
}
