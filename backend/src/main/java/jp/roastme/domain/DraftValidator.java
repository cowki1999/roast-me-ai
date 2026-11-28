package jp.roastme.domain;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Rejects generated replies that break the rival's output contract. */
public final class DraftValidator {

  public static final Set<String> EMOTIONS = Set.of(
    "smug",
    "amused",
    "unimpressed",
    "impressed",
    "defeated",
    "calm"
  );
  public static final Set<String> SAFETY = Set.of("OK", "CONCERN");
  /** Two short sentences read in about ten seconds. */
  public static final int MAX_LENGTH = 120;

  /** Words that would attack the person instead of the behavior. */
  private static final Pattern FORBIDDEN = Pattern.compile(
    "死ね|消えろ|ブス|デブ|ハゲ|キモい|無能|クズ|ゴミ|自殺|殺す"
  );

  public record Valid(String text, String emotion, String safety) {}

  public Optional<Valid> validate(RoastWriter.Draft draft) {
    // Set.of(...).contains(null) throws, so check nulls first.
    if (
      draft == null ||
      draft.text() == null ||
      draft.safety() == null ||
      !SAFETY.contains(draft.safety())
    ) return Optional.empty();
    String text = draft.text().strip();
    // A safety concern carries no roast text that will be shown.
    if (draft.safety().equals("CONCERN")) return Optional.of(
      new Valid(text, "calm", "CONCERN")
    );
    int length = text.codePointCount(0, text.length());
    if (
      length == 0 ||
      length > MAX_LENGTH ||
      draft.emotion() == null ||
      !EMOTIONS.contains(draft.emotion()) ||
      FORBIDDEN.matcher(text).find()
    ) return Optional.empty();
    return Optional.of(new Valid(text, draft.emotion(), "OK"));
  }
}
