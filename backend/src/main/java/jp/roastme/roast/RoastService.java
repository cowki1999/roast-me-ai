package jp.roastme.roast;

import static jp.roastme.shared.Rows.m;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jp.roastme.budget.BudgetService;
import jp.roastme.domain.DraftValidator;
import jp.roastme.domain.RoastWriter;
import jp.roastme.domain.TemplateRoaster;
import jp.roastme.settings.SettingsService;
import jp.roastme.shared.Owner;
import jp.roastme.shared.Rows;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the rival's replies and decides whether each may be shown. Progress
 * reports are answered by the LLM when it is configured, the owner is not
 * paused and the monthly budget allows; everything else, and every failure,
 * falls back to templates.
 */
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

  static final int CONTEXT_REPORTS = 3;
  static final int CONTEXT_REMARKS = 2;

  private final JdbcTemplate db;
  private final Clock clock;
  private final SettingsService settings;
  private final RoastWriter writer;
  private final BudgetService budget;
  private final TemplateRoaster templates = new TemplateRoaster();
  private final DraftValidator validator = new DraftValidator();

  public RoastService(
    JdbcTemplate db,
    Clock clock,
    SettingsService settings,
    RoastWriter writer,
    BudgetService budget
  ) {
    this.db = db;
    this.clock = clock;
    this.settings = settings;
    this.writer = writer;
    this.budget = budget;
  }

  private record Row(
    String kind,
    String intensity,
    String text,
    String templateId,
    String emotion,
    String safety,
    String provider,
    String promptVersion,
    UUID llmCallId,
    List<UUID> sources
  ) {}

  public UUID create(Request req) {
    boolean paused = settings.paused();
    String intensity = settings.intensity();
    UUID callId = null;
    if (
      !req.victory() &&
      !paused &&
      req.progressId() != null &&
      writer.enabled() &&
      budget.allowsCall()
    ) {
      var generated = generate(req, intensity);
      if (generated.row() != null) return insert(req, generated.row());
      callId = generated.callId();
    }
    return insert(req, template(req, paused, intensity, callId));
  }

  private record Generated(Row row, UUID callId) {}

  private Generated generate(Request req, String intensity) {
    var goal = Rows.one(db, "SELECT * FROM goals WHERE id=?", req.goalId());
    var report = Rows.one(
      db,
      "SELECT * FROM progress_logs WHERE id=?",
      req.progressId()
    );
    var history = db.queryForList(
      "SELECT id,progress_category,body FROM progress_logs WHERE goal_id=? AND user_id=? AND deleted_at IS NULL AND id<>? ORDER BY created_at DESC,id DESC LIMIT ?",
      req.goalId(),
      Owner.ID,
      req.progressId(),
      CONTEXT_REPORTS
    );
    // Only remarks still shown; hidden ones may quote deleted reports.
    var remarks = db.queryForList(
      "SELECT body FROM roasts WHERE goal_id=? AND user_id=? AND visibility='VISIBLE' AND response_kind='TAUNT' ORDER BY created_at DESC,id DESC LIMIT ?",
      String.class,
      req.goalId(),
      Owner.ID,
      CONTEXT_REMARKS
    );
    var brief = new RoastWriter.Brief(
      settings.rivalName(),
      intensity,
      (String) goal.get("title"),
      (String) goal.get("success_criteria"),
      (String) goal.get("description"),
      req.category(),
      (String) report.get("body"),
      history
        .stream()
        .map(r ->
          new RoastWriter.Report(
            (String) r.get("progress_category"),
            (String) r.get("body")
          )
        )
        .toList(),
      remarks
    );
    RoastWriter.Attempt attempt;
    long started = System.nanoTime();
    try {
      attempt = writer.write(brief);
    } catch (RuntimeException e) {
      attempt = RoastWriter.Attempt.failed(
        "unknown",
        "unknown",
        true,
        (System.nanoTime() - started) / 1_000_000,
        "WRITER_EXCEPTION"
      );
    }
    var valid = attempt.outcome() == RoastWriter.Outcome.OK
      ? validator.validate(attempt.draft())
      : java.util.Optional.<DraftValidator.Valid>empty();
    String outcome = attempt.outcome() == RoastWriter.Outcome.OK
      ? valid.isPresent() ? "OK" : "INVALID"
      : attempt.outcome().name();
    UUID callId = budget.record(req.trigger(), attempt, outcome);
    if (valid.isEmpty()) return new Generated(null, callId);
    var v = valid.get();
    if (v.safety().equals("CONCERN")) {
      // Same as a local risk hit: stop roasting, reply calmly, never show the draft.
      settings.autoPause();
      var calm = templates.reply(
        req.category(),
        req.successCriteria(),
        intensity,
        null,
        true,
        false
      );
      return new Generated(
        new Row(
          "NEUTRAL",
          intensity,
          calm.text(),
          calm.templateId(),
          "calm",
          "CONCERN",
          attempt.model(),
          attempt.promptVersion(),
          callId,
          List.of(req.progressId())
        ),
        callId
      );
    }
    var sources = new ArrayList<UUID>();
    sources.add(req.progressId());
    history.forEach(r -> sources.add((UUID) r.get("id")));
    return new Generated(
      new Row(
        "TAUNT",
        intensity,
        v.text(),
        "llm",
        v.emotion(),
        "OK",
        attempt.model(),
        attempt.promptVersion(),
        callId,
        sources
      ),
      callId
    );
  }

  private Row template(
    Request req,
    boolean paused,
    String intensity,
    UUID callId
  ) {
    var previous = db.queryForList(
      "SELECT template_id FROM roasts WHERE goal_id=? AND user_id=? ORDER BY created_at DESC,id DESC LIMIT 1",
      req.goalId(),
      Owner.ID
    );
    String last = previous.isEmpty()
      ? null
      : (String) previous.get(0).get("template_id");
    var reply = templates.reply(
      req.category(),
      req.successCriteria(),
      intensity,
      last,
      paused,
      req.victory()
    );
    String kind = req.victory() ? "VICTORY" : paused ? "NEUTRAL" : "TAUNT";
    String emotion = req.victory()
      ? "defeated"
      : paused
        ? "calm"
        : switch (req.category()) {
          case "DONE" -> "impressed";
          case "NOT_DONE" -> "unimpressed";
          default -> "smug";
        };
    return new Row(
      kind,
      intensity,
      reply.text(),
      reply.templateId(),
      emotion,
      null,
      "template",
      "template-v1",
      callId,
      req.progressId() == null ? List.of() : List.of(req.progressId())
    );
  }

  private UUID insert(Request req, Row row) {
    UUID id = UUID.randomUUID();
    db.update(
      "INSERT INTO roasts(id,user_id,goal_id,progress_log_id,trigger,response_kind,persona_id,voice_id,intensity,body,template_id,emotion,safety_flag,provider,prompt_version,llm_call_id,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
      id,
      Owner.ID,
      req.goalId(),
      req.progressId(),
      req.trigger(),
      row.kind(),
      "rival",
      "pending",
      row.intensity(),
      row.text(),
      row.templateId(),
      row.emotion(),
      row.safety(),
      row.provider(),
      row.promptVersion(),
      row.llmCallId(),
      Timestamp.from(clock.instant())
    );
    for (UUID source : row.sources()) db.update(
      "INSERT INTO roast_context_sources VALUES (?,?)",
      id,
      source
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
      "emotion",
      hidden ? null : r.get("emotion"),
      "createdAt",
      r.get("created_at")
    );
  }

  /** Whether replies are generated now, and this month's spend. */
  public Map<String, Object> generation() {
    var s = budget.snapshot();
    return m(
      "enabled",
      writer.enabled(),
      "monthlySpentMicroUsd",
      s.monthlySpentMicroUsd(),
      "monthlyLimitMicroUsd",
      s.monthlyLimitMicroUsd()
    );
  }
}
