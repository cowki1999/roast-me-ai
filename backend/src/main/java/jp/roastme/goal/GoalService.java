package jp.roastme.goal;

import static jp.roastme.shared.Rows.m;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import jp.roastme.roast.RoastService;
import jp.roastme.safety.SafetyService;
import jp.roastme.shared.ApiException;
import jp.roastme.shared.CommandResult;
import jp.roastme.shared.Idempotency;
import jp.roastme.shared.Owner;
import jp.roastme.shared.Page;
import jp.roastme.shared.Rows;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Declaring, listing, achieving and abandoning goals. */
@Service
@Transactional
public class GoalService {

  public record GoalInput(
    String title,
    String successCriteria,
    String description,
    String category,
    LocalDate deadline
  ) {}

  private static final Set<String> CATEGORIES = Set.of(
    "STUDY",
    "HEALTH",
    "WORK",
    "HABIT",
    "CREATIVE",
    "OTHER"
  );

  private final JdbcTemplate db;
  private final Clock clock;
  private final Idempotency idempotency;
  private final RoastService roasts;
  private final SafetyService safety;

  public GoalService(
    JdbcTemplate db,
    Clock clock,
    Idempotency idempotency,
    RoastService roasts,
    SafetyService safety
  ) {
    this.db = db;
    this.clock = clock;
    this.idempotency = idempotency;
    this.roasts = roasts;
    this.safety = safety;
  }

  public Map<String, Object> row(UUID id) {
    return Rows.one(
      db,
      "SELECT * FROM goals WHERE id=? AND user_id=?",
      id,
      Owner.ID
    );
  }

  /** The goal row, or 409 when the goal no longer accepts reports. */
  public Map<String, Object> requireActive(UUID id) {
    var goal = row(id);
    if (!goal.get("status").equals("ACTIVE")) throw new ApiException(
      409,
      "INVALID_STATE_TRANSITION",
      "この目標への投稿は終了しています。"
    );
    return goal;
  }

  public static Map<String, Object> view(Map<String, Object> r) {
    return m(
      "id",
      r.get("id"),
      "title",
      r.get("title"),
      "successCriteria",
      r.get("success_criteria"),
      "description",
      r.get("description"),
      "category",
      r.get("category"),
      "deadline",
      r.get("deadline"),
      "status",
      r.get("status"),
      "createdAt",
      r.get("created_at"),
      "achievedAt",
      r.get("achieved_at"),
      "abandonedAt",
      r.get("abandoned_at")
    );
  }

  public Map<String, Object> get(UUID id) {
    return view(row(id));
  }

  private CommandResult render(Idempotency.Outcome o) {
    var ids = o.ids();
    return new CommandResult(
      o.status(),
      m(
        "goal",
        get(ids.goal()),
        "roast",
        ids.roast() == null ? null : roasts.view(ids.roast())
      )
    );
  }

  public CommandResult create(String key, GoalInput in) {
    Owner.lock(db);
    return render(
      idempotency.run(key, "goal:" + in, 201, () -> {
        String title = Rows.text(in.title(), 100, true);
        String criteria = Rows.text(in.successCriteria(), 1000, true);
        String description = Rows.text(in.description(), 1000, false);
        String category = Rows.allowed(
          in.category() == null ? "OTHER" : in.category(),
          CATEGORIES
        );
        if (
          in.deadline() != null &&
          in.deadline().isBefore(
            LocalDate.now(clock.withZone(ZoneId.of("Asia/Tokyo")))
          )
        ) throw new ApiException(
          400,
          "VALIDATION_ERROR",
          "期限には今日以降の日付を指定してください。"
        );
        safety.screen(title + criteria + description);
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        db.update(
          "INSERT INTO goals(id,user_id,title,success_criteria,description,category,deadline,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?)",
          id,
          Owner.ID,
          title,
          criteria,
          description,
          category,
          in.deadline(),
          now,
          now
        );
        UUID roast = roasts.create(
          new RoastService.Request(
            id,
            criteria,
            null,
            "GOAL_DECLARED",
            "DECLARATION",
            false
          )
        );
        return new Idempotency.Ids(id, null, roast);
      })
    );
  }

  public CommandResult close(UUID id, String key, boolean achieve) {
    Owner.lock(db);
    return render(
      idempotency.run(key, "close:" + id + ":" + achieve, 200, () -> {
        var goal = requireActive(id);
        Timestamp now = Timestamp.from(clock.instant());
        db.update(
          "UPDATE goals SET status=?,updated_at=?,achieved_at=?,abandoned_at=? WHERE id=? AND user_id=?",
          achieve ? "ACHIEVED" : "ABANDONED",
          now,
          achieve ? now : null,
          achieve ? null : now,
          id,
          Owner.ID
        );
        UUID roast = achieve
          ? roasts.create(
            new RoastService.Request(
              id,
              (String) goal.get("success_criteria"),
              null,
              "GOAL_ACHIEVED",
              "DONE",
              true
            )
          )
          : null;
        return new Idempotency.Ids(id, null, roast);
      })
    );
  }

  public Map<String, Object> list(String status, int limit, String cursor) {
    var page = Page.of(cursor, limit);
    if (status != null) Rows.allowed(
      status,
      Set.of("ACTIVE", "ACHIEVED", "ABANDONED")
    );
    var slice = page.slice(
      db.queryForList(
        "SELECT * FROM goals WHERE user_id=? AND (?::text IS NULL OR status=?) AND (created_at,id)<(?,?) ORDER BY created_at DESC,id DESC LIMIT ?",
        Owner.ID,
        status,
        status,
        page.at(),
        page.id(),
        page.limit() + 1
      )
    );
    return m(
      "items",
      slice.rows().stream().map(GoalService::view).toList(),
      "nextCursor",
      slice.nextCursor()
    );
  }
}
