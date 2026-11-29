package jp.roastme.voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import jp.roastme.domain.SpeechSynthesizer.MouthCue;
import tools.jackson.databind.JsonNode;

/**
 * Turns a VOICEVOX audio query into mouth cues. Lengths in the query are
 * nominal, so the cues are stretched to the duration of the real audio.
 */
final class MouthTimeline {

  private static final Set<String> VOWELS = Set.of("a", "i", "u", "e", "o");
  /** Lips meet for these consonants, so the mouth closes before the vowel. */
  private static final Set<String> LIP_CONSONANTS = Set.of(
    "m",
    "my",
    "b",
    "by",
    "p",
    "py"
  );

  private MouthTimeline() {}

  private static double num(JsonNode node, String field) {
    JsonNode v = node.get(field);
    return v == null || v.isNull() ? 0 : v.asDouble();
  }

  static List<MouthCue> from(JsonNode query, long audioMs) {
    record Span(String shape, double seconds) {}
    var spans = new ArrayList<Span>();
    spans.add(new Span("closed", num(query, "prePhonemeLength")));
    double pauseScale = query.has("pauseLengthScale")
      ? num(query, "pauseLengthScale")
      : 1;
    JsonNode fixedPause = query.get("pauseLength");
    for (JsonNode phrase : query.get("accent_phrases")) {
      for (JsonNode mora : phrase.get("moras")) {
        String vowel = mora.get("vowel").asString().toLowerCase();
        String consonant = mora.hasNonNull("consonant")
          ? mora.get("consonant").asString()
          : null;
        double consonantLength = num(mora, "consonant_length");
        String shape = VOWELS.contains(vowel) ? vowel : "closed";
        if (consonant != null && LIP_CONSONANTS.contains(consonant)) {
          spans.add(new Span("closed", consonantLength));
          spans.add(new Span(shape, num(mora, "vowel_length")));
        } else spans.add(
          new Span(shape, consonantLength + num(mora, "vowel_length"))
        );
      }
      JsonNode pause = phrase.get("pause_mora");
      if (pause != null && !pause.isNull()) spans.add(
        new Span(
          "closed",
          fixedPause != null && !fixedPause.isNull()
            ? fixedPause.asDouble()
            : num(pause, "vowel_length") * pauseScale
        )
      );
    }
    spans.add(new Span("closed", num(query, "postPhonemeLength")));

    double total = spans.stream().mapToDouble(Span::seconds).sum();
    double scale = total > 0 ? audioMs / (total * 1000) : 0;
    var cues = new ArrayList<MouthCue>();
    double at = 0;
    for (var span : spans) {
      long start = Math.round(at * 1000 * scale);
      at += span.seconds();
      long end = Math.round(at * 1000 * scale);
      if (end <= start) continue;
      var last = cues.isEmpty() ? null : cues.get(cues.size() - 1);
      // Merge neighbours with the same shape so playback has fewer switches.
      if (last != null && last.shape().equals(span.shape())) cues.set(
        cues.size() - 1,
        new MouthCue(last.shape(), last.startMs(), end)
      );
      else cues.add(new MouthCue(span.shape(), start, end));
    }
    return cues;
  }

  /** Duration of a 16-bit PCM WAV, read from its header. */
  static long wavDurationMs(byte[] wav) {
    if (wav.length < 44) return 0;
    int rate = le32(wav, 24);
    int channels = le16(wav, 22);
    int bits = le16(wav, 34);
    int pos = 12;
    while (pos + 8 <= wav.length) {
      int size = le32(wav, pos + 4);
      if (
        wav[pos] == 'd' &&
        wav[pos + 1] == 'a' &&
        wav[pos + 2] == 't' &&
        wav[pos + 3] == 'a'
      ) {
        long bytesPerSecond = (long) rate * channels * (bits / 8);
        return bytesPerSecond == 0 ? 0 : (size * 1000L) / bytesPerSecond;
      }
      pos += 8 + size + (size & 1);
    }
    return 0;
  }

  private static int le16(byte[] b, int i) {
    return (b[i] & 0xff) | (b[i + 1] & 0xff) << 8;
  }

  private static int le32(byte[] b, int i) {
    return le16(b, i) | le16(b, i + 2) << 16;
  }
}
