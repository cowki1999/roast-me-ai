package jp.roastme.domain;

import java.util.Map;

/**
 * Fixed replies in the rival's voice (俺 / お前, calm sarcasm). Used for goal
 * declarations, victories, while paused, and whenever generation is off or
 * fails. Same rules as generated replies: tease the behavior only, never blame
 * rest or illness, never raise the bar.
 */
public final class TemplateRoaster {

  public record Reply(String text, String templateId) {}

  /** Long criteria would turn a ten-second line into a speech. */
  static final int CRITERIA_MAX = 30;

  private static final String C = "{c}";

  // category -> intensity -> variants. {c} is the quoted success criteria.
  private static final Map<String, Map<String, String[]>> LINES = Map.of(
    "DECLARATION",
    Map.of(
      "MILD",
      new String[] {
        "『{c}』か。いいじゃん、楽しみにしてるよ。",
        "『{c}』ね。お前のペースでいいから、見せてくれよ。",
      },
      "NORMAL",
      new String[] {
        "『{c}』ね。言うのは簡単だよな。まあ、見ててやるよ。",
        "『{c}』か。宣言しただけで満足するなよ？",
      },
      "SAVAGE",
      new String[] {
        "『{c}』？ 大きく出たな。口だけじゃないところ、見せてみろよ。",
        "『{c}』ね。俺は先に行ってるから、せいぜい追いついてこい。",
      }
    ),
    "DONE",
    Map.of(
      "MILD",
      new String[] {
        "やり切ったんだな。やるじゃん、次も見てるよ。",
        "今日はちゃんと進めたな。その調子で続けろよ。",
      },
      "NORMAL",
      new String[] {
        "へえ、やり切ったのか。まあ、続かなきゃ意味ないけどな。",
        "今日はやったんだな。一日だけで調子に乗るなよ？",
      },
      "SAVAGE",
      new String[] {
        "やり切ったか、ちょっとは認めてやる。で、明日も同じこと言えるのか？",
        "今日はやったな。俺はとっくに次に進んでるけどな。",
      }
    ),
    "PARTIAL",
    Map.of(
      "MILD",
      new String[] {
        "一歩は進んだな。『{c}』まで、少しずつでいいから続けろよ。",
        "途中まででも前には進んでる。次はもう少し見せてくれ。",
      },
      "NORMAL",
      new String[] {
        "一歩は進んだな。『{c}』って宣言、忘れてないよな？",
        "途中までか。残りは明日のお前に任せるってわけね。",
      },
      "SAVAGE",
      new String[] {
        "途中までね。『{c}』には、そのペースでいつ届くんだ？",
        "途中まで、か。俺ならもう終わらせてるけどな。",
      }
    ),
    "NOT_DONE",
    Map.of(
      "MILD",
      new String[] {
        "今日はできなかったか。まあ、明日取り返せばいい。",
        "そういう日もあるさ。次は期待してるからな。",
      },
      "NORMAL",
      new String[] {
        "できなかったか。ふうん、次は口だけじゃないところ見せろよ。",
        "今日はなしか。その分、俺が先に行かせてもらうよ。",
      },
      "SAVAGE",
      new String[] {
        "できなかった、ね。『{c}』って宣言したのは誰だっけ？",
        "今日はゼロか。差が開くのを黙って見てるつもりか？",
      }
    ),
    "REST",
    Map.of(
      "MILD",
      new String[] {
        "休むって決めたんだな。しっかり休んで、また見せてくれ。",
        "休むのも作戦のうちだ。戻ってくるのを待ってるよ。",
      },
      "NORMAL",
      new String[] {
        "今日は休みか。休んだ分、次はちゃんと実力見せろよ。",
        "休むのはいい。でも、戻ってこなかったら俺の勝ちな。",
      },
      "SAVAGE",
      new String[] {
        "休むのは自由だ。その間に俺がどこまで行くか、見てろよ。",
        "休みね。休み明けに言い訳はなしだぞ。",
      }
    ),
    "UNWELL",
    Map.of(
      "MILD",
      new String[] {
        "体調が悪いならまず休め。治ったらまた勝負しよう。",
        "無理はするなよ。元気になってからが本番だ。",
      },
      "NORMAL",
      new String[] {
        "休む判断に文句はないよ。治ったら、また実力見せろよ。",
        "体調崩してる相手に勝っても嬉しくない。ちゃんと治してこい。",
      },
      "SAVAGE",
      new String[] {
        "まずは治せ。万全のお前に勝たないと意味ないからな。",
        "休むのは当然だ。治ったら、手加減なしでいくぞ。",
      }
    )
  );

  static String shorten(String criteria) {
    String c = criteria == null ? "" : criteria.strip().replaceAll("\\s+", " ");
    if (c.codePointCount(0, c.length()) <= CRITERIA_MAX) return c;
    return c.substring(0, c.offsetByCodePoints(0, CRITERIA_MAX - 1)) + "…";
  }

  public Reply reply(
    String category,
    String criteria,
    String intensity,
    String previous,
    boolean paused,
    boolean victory
  ) {
    String c = shorten(criteria);
    if (victory) return new Reply(
      "『" + c + "』、本当にやり切ったんだな。くそ、今回はお前の勝ちだ。認めるよ。",
      "victory"
    );
    if (paused) return new Reply("記録しました。", "paused");
    var byIntensity = LINES.getOrDefault(category, LINES.get("DECLARATION"));
    String level = byIntensity.containsKey(intensity) ? intensity : "NORMAL";
    String[] variants = byIntensity.get(level);
    String base = (LINES.containsKey(category) ? category : "DECLARATION") +
    ":" +
    level +
    ":";
    // Rotate so the same goal never hears the same line twice in a row.
    int variant = 0;
    if (previous != null && previous.startsWith(base)) {
      try {
        variant =
          (Integer.parseInt(previous.substring(base.length())) + 1) %
          variants.length;
      } catch (NumberFormatException ignored) {}
    }
    return new Reply(variants[variant].replace(C, c), base + variant);
  }
}
