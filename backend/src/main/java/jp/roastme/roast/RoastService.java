package jp.roastme.roast;

import static jp.roastme.shared.Rows.m;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import jp.roastme.domain.TemplateRoaster;
import jp.roastme.settings.SettingsService;
import jp.roastme.shared.Owner;
import jp.roastme.shared.Rows;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates the rival's replies and decides whether each may be shown. */
@Service
@Transactional
public class RoastService {

  /** What the rival is replying to. */
  public record Request(
    UUID goalId,
    String successCriteria,
    UUID progressId,
    String trigger,
    String category,
    boolean victory
  ) {}

  private final JdbcTemplate db;
  private final Clock clock;
  private final SettingsService settings;
  private final TemplateRoaster templates = new TemplateRoaster();

  public RoastService(JdbcTemplate db, Clock clock, SettingsService settings) {
    this.db = db;
    this.clock = clock;
    this.settings = settings;
  }

  public UUID create(Request req) {
    var previous = db.queryForList(
      "SELECT template_id FROM roasts WHERE goal_id=? AND user_id=? ORDER BY created_at DESC,id DESC LIMIT 1",
      req.goalId(),
      Owner.ID
    );
    String last = previous.isEmpty()
      ? null
      : (String) previous.get(0).get("template_id");
    boolean paused = settings.paused();
    String intensity = settings.intensity();
    var reply = templates.reply(
      req.category(),
      req.successCriteria(),
      intensity,
      last,
      paused,
      req.victory()
    );
    String kind = req.victory() ? "VICTORY" : paused ? "NEUTRAL" : "TAUNT";
    UUID id = UUID.randomUUID();
    db.update(
      "INSERT INTO roasts(id,user_id,goal_id,progress_log_id,trigger,response_kind,persona_id,voice_id,intensity,body,template_id,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
      id,
      Owner.ID,
      req.goalId(),
      req.progressId(),
      req.trigger(),
      kind,
      "rival",
      "pending",
      intensity,
      reply.text(),
      reply.templateId(),
      Timestamp.from(clock.instant())
    );
    if (req.progressId() != null) db.update(
      "INSERT INTO roast_context_sources VALUES (?,?)",
      id,
      req.progressId()
    );
    return id;
  }

  /** Hides every roast that used the report as context. */
  public void suppressBySource(UUID progressId) {
    db.update(
      "UPDATE roasts SET visibility='SUPPRESSED',suppression_reason='SOURCE_DELETED' WHERE user_id=? AND id IN (SELECT roast_id FROM roast_context_sources WHERE progress_log_id=?)",
      Owner.ID,
      progressId
    );
  }

  public Map<String, Object> view(UUID id) {
    var r = Rows.one(
      db,
      "SELECT * FROM roasts WHERE id=? AND user_id=?",
      id,
      Owner.ID
    );
    boolean hidden =
      r.get("visibility").equals("SUPPRESSED") ||
      (settings.paused() && r.get("response_kind").equals("TAUNT"));
    return m(
      "id",
      id,
      "visibility",
      hidden ? "SUPPRESSED" : "VISIBLE",
      "personaId",
      r.get("persona_id"),
      "intensity",
      r.get("intensity"),
      "text",
      hidden ? null : r.get("body"),
      "createdAt",
      r.get("created_at")
    );
  }
}
