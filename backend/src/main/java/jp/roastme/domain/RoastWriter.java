package jp.roastme.domain;

import java.util.List;

/**
 * Port to the text generator that writes the rival's reply. Implementations
 * never throw: every outcome, including failures, comes back as an
 * {@link Attempt} so its cost can be recorded.
 */
public interface RoastWriter {
  /** False when no generator is configured; callers use templates instead. */
  boolean enabled();

  Attempt write(Brief brief);

  /** A past report the rival may refer to. */
  record Report(String category, String body) {}

  /** Everything the rival may know when replying. */
  record Brief(
    String rivalName,
    String intensity,
    String goalTitle,
    String successCriteria,
    String goalDescription,
    String category,
    String body,
    List<Report> recentReports,
    List<String> recentRemarks
  ) {}

  /** What the generator proposed, before validation. */
  record Draft(String text, String emotion, String safety) {}

  enum Outcome {
    OK,
    REFUSED,
    FAILED,
  }

  /**
   * @param costUnknown true when the request may have been billed but usage is
   *     unknown (timeout, dropped connection); the budget then books an upper bound
   */
  record Attempt(
    Outcome outcome,
    Draft draft,
    String model,
    String promptVersion,
    int inputTokens,
    int outputTokens,
    boolean costUnknown,
    long latencyMs,
    String errorCode
  ) {
    public static Attempt failed(
      String model,
      String promptVersion,
      boolean costUnknown,
      long latencyMs,
      String errorCode
    ) {
      return new Attempt(
        Outcome.FAILED,
        null,
        model,
        promptVersion,
        0,
        0,
        costUnknown,
        latencyMs,
        errorCode
      );
    }
  }
}
