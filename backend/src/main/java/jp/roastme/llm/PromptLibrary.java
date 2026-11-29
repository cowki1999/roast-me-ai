package jp.roastme.llm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import jp.roastme.domain.RoastWriter.Brief;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** The versioned prompts in resources/prompts and how a brief is rendered. */
@Component
public class PromptLibrary {

  /** Bump when any prompt file changes; stored with every generated roast. */
  public static final String VERSION = "rival-v2";

  private static final Map<String, String> CATEGORY = Map.of(
    "DONE",
    "できた",
    "PARTIAL",
    "一部できた",
    "NOT_DONE",
    "できなかった",
    "REST",
    "意図的な休み",
    "UNWELL",
    "体調不良"
  );

  private final String system = read("prompts/system.md");
  private final Map<String, String> intensity = Map.of(
    "MILD",
    read("prompts/intensity/MILD.md"),
    "NORMAL",
    read("prompts/intensity/NORMAL.md"),
    "SAVAGE",
    read("prompts/intensity/SAVAGE.md")
  );

  private static String read(String path) {
    try {
      return new ClassPathResource(path)
        .getContentAsString(StandardCharsets.UTF_8)
        .strip();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public String system(String rivalName, String level) {
    return (
      system.replace("{name}", quote(rivalName)) +
      "\n\n" +
      intensity.getOrDefault(level, intensity.get("NORMAL"))
    );
  }

  /** User-written text is data: keep it from closing the data block. */
  static String quote(String text) {
    return text == null ? "" : text.replace("<", "＜").replace(">", "＞");
  }

  public String user(Brief b) {
    var s = new StringBuilder("<data>\n");
    s.append("目標: ").append(quote(b.goalTitle())).append('\n');
    s.append("勝利条件: ").append(quote(b.successCriteria())).append('\n');
    if (b.goalDescription() != null && !b.goalDescription().isBlank()) s
      .append("取り組み方・宣言: ")
      .append(quote(b.goalDescription()))
      .append('\n');
    s.append("\n今回の報告（").append(label(b.category())).append("）:\n");
    s.append(quote(b.body())).append('\n');
    if (!b.recentReports().isEmpty()) {
      s.append("\nこれまでの報告（新しい順）:\n");
      for (var r : b.recentReports()) s
        .append("- （")
        .append(label(r.category()))
        .append("）")
        .append(quote(r.body()))
        .append('\n');
    }
    if (!b.recentRemarks().isEmpty()) {
      s.append("\n直近のライバルの発言（新しい順）:\n");
      for (var r : b.recentRemarks()) s.append("- ").append(quote(r)).append('\n');
    }
    return s.append("</data>").toString();
  }

  private static String label(String category) {
    return CATEGORY.getOrDefault(category, category);
  }
}
