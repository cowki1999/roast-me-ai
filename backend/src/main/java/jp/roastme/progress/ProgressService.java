package jp.roastme.progress;

import static jp.roastme.shared.Rows.m;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import jp.roastme.goal.GoalService;
import jp.roastme.roast.RoastService;
import jp.roastme.safety.SafetyService;
import jp.roastme.shared.CommandResult;
import jp.roastme.shared.Idempotency;
import jp.roastme.shared.Owner;
import jp.roastme.shared.Rows;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Progress reports and their deletion. */
@Service
@Transactional
public class ProgressService {

  public record ProgressInput(String body, String progressCategory) {}

  private static final Set<String> CATEGORIES = Set.of(
    "DONE",
    "PARTIAL",
    "NOT_DONE",
    "REST",
    "UNWELL"
  );

  private final JdbcTemplate db;
  private final Clock clock;
  private final Idempotency idempotency;
  private final GoalService goals;
  private final RoastService roasts;
  private final SafetyService safety;

  public ProgressService(
    JdbcTemplate db,
    Clock clock,
    Idempotency idempotency,
    GoalService goals,
    RoastService roasts,
    SafetyService safety
  ) {
    this.db = db;
    this.clock = clock;
    this.idempotency = idempotency;
    this.goals = goals;
    this.roasts = roasts;
    this.safety = safety;
  }

  public static Map<String, Object> view(Map<String, Object> r) {
    return m(
      "id",
      r.get("id"),
      "goalId",
      r.get("goal_id"),
      "body",
      r.get("body"),
      "progressCategory",
      r.get("progress_category"),
      "createdAt",
      r.get("created_at")
    );
  }

  public CommandResult report(UUID goalId, String key, ProgressInput in) {
    Owner.lock(db);
    var outcome = idempotency.run(
      key,
      "progress:" + goalId + ":" + in,
      201,
      () -> {
        var goal = goals.requireActive(goalId);
        String body = Rows.text(in.body(), 1000, true);
        String category = Rows.allowed(in.progressCategory(), CATEGORIES);
        safety.screen(body);
        UUID id = UUID.randomUUID();
        db.update(
          "INSERT INTO progress_logs(id,goal_id,user_id,body,progress_category,created_at) VALUES (?,?,?,?,?,?)",
          id,
          goalId,
          Owner.ID,
          body,
          category,
          Timestamp.from(clock.instant())
        );
        UUID roast = roasts.create(
          new RoastService.Request(
            goalId,
            (String) goal.get("success_criteria"),
            id,
            "PROGRESS_REPORTED",
            category,
            false
          )
        );
        return new Idempotency.Ids(goalId, id, roast);
      }
    );
    var live = db.queryForList(
      "SELECT * FROM progress_logs WHERE id=? AND user_id=? AND deleted_at IS NULL",
      outcome.ids().progress(),
      Owner.ID
    );
    return new CommandResult(
      outcome.status(),
      m(
        "progressLog",
        live.isEmpty() ? null : view(live.get(0)),
        "roast",
        roasts.view(outcome.ids().roast())
      )
    );
  }

  public void delete(UUID goalId, UUID id) {
    Owner.lock(db);
    goals.row(goalId);
    Rows.one(
      db,
      "SELECT id FROM progress_logs WHERE id=? AND goal_id=? AND user_id=?",
      id,
      goalId,
      Owner.ID
    );
    db.update(
      "UPDATE progress_logs SET deleted_at=COALESCE(deleted_at,?) WHERE id=?",
      Timestamp.from(clock.instant()),
      id
    );
    roasts.suppressBySource(id);
  }
}
