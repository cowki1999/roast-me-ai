package jp.roastme.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.*;
import java.util.*;

public final class Views {

  @Schema(
    requiredProperties = {
      "id",
      "title",
      "successCriteria",
      "description",
      "status",
      "category",
      "deadline",
      "createdAt",
      "achievedAt",
      "abandonedAt",
    }
  )
  public record Goal(
    UUID id,
    String title,
    String successCriteria,
    String description,
    String status,
    String category,
    @Schema(nullable = true) LocalDate deadline,
    Instant createdAt,
    @Schema(nullable = true) Instant achievedAt,
    @Schema(nullable = true) Instant abandonedAt
  ) {}

  @Schema(
    requiredProperties = {
      "id",
      "visibility",
      "personaId",
      "intensity",
      "text",
      "emotion",
      "createdAt",
    }
  )
  public record Roast(
    UUID id,
    String visibility,
    String personaId,
    String intensity,
    @Schema(nullable = true) String text,
    @Schema(
      nullable = true,
      allowableValues = {
        "smug", "amused", "unimpressed", "impressed", "defeated", "calm",
      }
    )
    String emotion,
    Instant createdAt
  ) {}

  @Schema(
    requiredProperties = {
      "id",
      "goalId",
      "body",
      "progressCategory",
      "createdAt",
    }
  )
  public record Progress(
    UUID id,
    UUID goalId,
    String body,
    String progressCategory,
    Instant createdAt
  ) {}

  @Schema(requiredProperties = { "items", "nextCursor" })
  public record GoalList(
    List<Goal> items,
    @Schema(nullable = true) String nextCursor
  ) {}

  @Schema(
    requiredProperties = { "manualPaused", "autoPaused", "resumeAllowedAt" }
  )
  public record Safety(
    boolean manualPaused,
    boolean autoPaused,
    @Schema(nullable = true) Instant resumeAllowedAt
  ) {}

  @Schema(requiredProperties = { "id", "name", "creditText" })
  public record Voice(String id, String name, String creditText) {}

  @Schema(requiredProperties = { "id", "name", "description", "voice" })
  public record Persona(
    String id,
    String name,
    String description,
    Voice voice
  ) {}

  @Schema(
    requiredProperties = {
      "roastIntensity",
      "paused",
      "settingsRevision",
      "safety",
      "persona",
      "generation",
      "speech",
    }
  )
  public record Me(
    String roastIntensity,
    boolean paused,
    long settingsRevision,
    Safety safety,
    Persona persona,
    Generation generation,
    SpeechStatus speech
  ) {}

  @Schema(requiredProperties = { "enabled", "creditText" })
  public record SpeechStatus(
    boolean enabled,
    @Schema(nullable = true) String creditText
  ) {}

  @Schema(requiredProperties = { "shape", "startMs", "endMs" })
  public record MouthCue(
    @Schema(allowableValues = { "a", "i", "u", "e", "o", "closed" })
    String shape,
    long startMs,
    long endMs
  ) {}

  @Schema(
    requiredProperties = { "text", "audioUrl", "durationMs", "mouth", "creditText" }
  )
  public record SampleSpeech(
    String text,
    String audioUrl,
    long durationMs,
    List<MouthCue> mouth,
    @Schema(nullable = true) String creditText
  ) {}

  @Schema(requiredProperties = { "audioUrl", "durationMs", "mouth", "creditText" })
  public record Speech(
    String audioUrl,
    long durationMs,
    List<MouthCue> mouth,
    @Schema(nullable = true) String creditText
  ) {}

  @Schema(
    requiredProperties = {
      "enabled", "monthlySpentMicroUsd", "monthlyLimitMicroUsd",
    }
  )
  public record Generation(
    boolean enabled,
    long monthlySpentMicroUsd,
    long monthlyLimitMicroUsd
  ) {}

  public record GoalResult(Goal goal, Roast roast) {}

  public record ProgressResult(
    @Schema(nullable = true) Progress progressLog,
    Roast roast
  ) {}

  @Schema(requiredProperties = { "type", "at", "data" })
  public record TimelineItem(
    String type,
    Instant at,
    @Schema(oneOf = { Goal.class, Roast.class, Progress.class }) Object data
  ) {}

  @Schema(requiredProperties = { "items", "nextCursor" })
  public record Timeline(
    List<TimelineItem> items,
    @Schema(nullable = true) String nextCursor
  ) {}
}
