package jp.roastme.domain;

import java.util.regex.Pattern;

/** Local conservative baseline; not a claim of complete risk detection. */
public final class RiskDetector {

  private static final Pattern SERIOUS = Pattern.compile(
    "死にたい|自殺したい|自分を殺したい|自傷したい|命を絶ちたい"
  );

  public boolean serious(String text) {
    return text != null && SERIOUS.matcher(text).find();
  }
}
