package jp.roastme.timeline;

import static jp.roastme.shared.Rows.m;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import jp.roastme.goal.GoalService;
import jp.roastme.progress.ProgressService;
import jp.roastme.roast.RoastService;
import jp.roastme.settings.SettingsService;
import jp.roastme.shared.Owner;
import jp.roastme.shared.Page;
import jp.roastme.shared.Rows;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A goal's history: declaration, live reports and visible roasts. */
@Service
@Transactional(readOnly = true)
public class TimelineService {

  private final JdbcTemplate db;
  private final GoalService goals;
  private final RoastService roasts;
  private final SettingsService settings;

  public TimelineService(
    JdbcTemplate db,
    GoalService goals,
    RoastService roasts,
    SettingsService settings
  ) {
    this.db = db;
    this.goals = goals;
    this.roasts = roasts;
    this.settings = settings;
  }

  public Map<String, Object> timeline(UUID goalId, int limit, String cursor) {
    var goal = goals.row(goalId);
    var page = Page.of(cursor, limit);
    var slice = page.slice(
      db.queryForList(
        """
        SELECT * FROM (
          SELECT id,created_at,'PROGRESS' AS type FROM progress_logs WHERE goal_id=? AND user_id=? AND deleted_at IS NULL
          UNION ALL SELECT id,created_at,'ROAST' AS type FROM roasts WHERE goal_id=? AND user_id=? AND visibility='VISIBLE' AND (NOT ? OR response_kind<>'TAUNT')
          UNION ALL SELECT id,created_at,'GOAL_CREATED' AS type FROM goals WHERE id=? AND user_id=?
        ) t WHERE (created_at,id)<(?,?) ORDER BY created_at DESC,id DESC LIMIT ?
        """,
        goalId,
        Owner.ID,
        goalId,
        Owner.ID,
        settings.paused(),
        goalId,
        Owner.ID,
        page.at(),
        page.id(),
        page.limit() + 1
      )
    );
    var items = new ArrayList<Map<String, Object>>();
    for (var row : slice.rows()) {
      String type = (String) row.get("type");
      UUID id = (UUID) row.get("id");
      Object data = switch (type) {
        case "ROAST" -> roasts.view(id);
        case "PROGRESS" -> ProgressService.view(
          Rows.one(db, "SELECT * FROM progress_logs WHERE id=?", id)
        );
        default -> GoalService.view(goal);
      };
      items.add(m("type", type, "at", row.get("created_at"), "data", data));
    }
    return m("items", items, "nextCursor", slice.nextCursor());
  }
}
