package jp.roastme.llm;

import jp.roastme.domain.RoastWriter;

/**
 * Local stand-in for the LLM: replies deterministically from the brief, costs
 * nothing and calls no external service. Enabled with LLM_PROVIDER=stub.
 */
public class StubRoastWriter implements RoastWriter {

  @Override
  public boolean enabled() {
    return true;
  }

  @Override
  public Attempt write(Brief brief) {
    String fact = brief.body().codePointCount(0, brief.body().length()) > 20
      ? brief.body().substring(0, brief.body().offsetByCodePoints(0, 20)) + "…"
      : brief.body();
    String emotion = switch (brief.category()) {
      case "DONE" -> "impressed";
      case "NOT_DONE" -> "unimpressed";
      default -> "smug";
    };
    String text =
      "「" +
      fact +
      "」か。（スタブ応答・過去の報告" +
      brief.recentReports().size() +
      "件を参照）";
    return new Attempt(
      Outcome.OK,
      new Draft(text, emotion, "OK"),
      "stub",
      PromptLibrary.VERSION,
      0,
      0,
      false,
      0,
      null
    );
  }
}
