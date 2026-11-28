package jp.roastme.api;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.UUID;
import jp.roastme.goal.GoalService;
import jp.roastme.progress.ProgressService;
import jp.roastme.shared.CommandResult;
import jp.roastme.timeline.TimelineService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/goals")
public class GoalController {

  private final GoalService goals;
  private final ProgressService progress;
  private final TimelineService timeline;

  public GoalController(
    GoalService goals,
    ProgressService progress,
    TimelineService timeline
  ) {
    this.goals = goals;
    this.progress = progress;
    this.timeline = timeline;
  }

  static ResponseEntity<?> result(CommandResult r) {
    return ResponseEntity.status(r.status())
      .cacheControl(CacheControl.noStore())
      .body(r.body());
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(schema = @Schema(implementation = Views.GoalList.class))
  )
  @GetMapping
  Object list(
    @RequestParam(required = false) String status,
    @RequestParam(defaultValue = "20") int limit,
    @RequestParam(required = false) String cursor
  ) {
    return goals.list(status, limit, cursor);
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(schema = @Schema(implementation = Views.Goal.class))
  )
  @GetMapping("/{id}")
  Object get(@PathVariable UUID id) {
    return goals.get(id);
  }

  @ApiResponse(
    responseCode = "201",
    content = @Content(
      schema = @Schema(implementation = Views.GoalResult.class)
    )
  )
  @PostMapping
  ResponseEntity<?> create(
    @RequestHeader(value = "Idempotency-Key", required = false) String key,
    @RequestBody GoalService.GoalInput in
  ) {
    return result(goals.create(key, in));
  }

  @ApiResponse(
    responseCode = "201",
    content = @Content(
      schema = @Schema(implementation = Views.ProgressResult.class)
    )
  )
  @PostMapping("/{id}/progress")
  ResponseEntity<?> report(
    @PathVariable UUID id,
    @RequestHeader(value = "Idempotency-Key", required = false) String key,
    @RequestBody ProgressService.ProgressInput in
  ) {
    return result(progress.report(id, key, in));
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(
      schema = @Schema(implementation = Views.GoalResult.class)
    )
  )
  @PostMapping("/{id}/achieve")
  ResponseEntity<?> achieve(
    @PathVariable UUID id,
    @RequestHeader(value = "Idempotency-Key", required = false) String key
  ) {
    return result(goals.close(id, key, true));
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(
      schema = @Schema(implementation = Views.GoalResult.class)
    )
  )
  @PostMapping("/{id}/abandon")
  ResponseEntity<?> abandon(
    @PathVariable UUID id,
    @RequestHeader(value = "Idempotency-Key", required = false) String key
  ) {
    return result(goals.close(id, key, false));
  }

  @DeleteMapping("/{id}/progress/{progressId}")
  ResponseEntity<?> delete(
    @PathVariable UUID id,
    @PathVariable UUID progressId
  ) {
    progress.delete(id, progressId);
    return ResponseEntity.noContent().build();
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(schema = @Schema(implementation = Views.Timeline.class))
  )
  @GetMapping("/{id}/timeline")
  Object timeline(
    @PathVariable UUID id,
    @RequestParam(defaultValue = "20") int limit,
    @RequestParam(required = false) String cursor
  ) {
    return timeline.timeline(id, limit, cursor);
  }
}
