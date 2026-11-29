package jp.roastme.voice;

import static org.assertj.core.api.Assertions.*;

import jp.roastme.domain.SpeechSynthesizer.MouthCue;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MouthTimelineTest {

  // Trimmed VOICEVOX 0.25 audio_query for 「ちょっと、まって」 with an m-consonant mora.
  private static final String QUERY =
    """
    {"speedScale":1.0,"prePhonemeLength":0.1,"postPhonemeLength":0.1,"pauseLength":null,"pauseLengthScale":1.0,
     "accent_phrases":[
      {"moras":[
        {"text":"チョ","consonant":"ch","consonant_length":0.08,"vowel":"o","vowel_length":0.08},
        {"text":"ッ","consonant":null,"consonant_length":null,"vowel":"cl","vowel_length":0.16},
        {"text":"ト","consonant":"t","consonant_length":0.04,"vowel":"o","vowel_length":0.18}],
       "pause_mora":{"text":"、","consonant":null,"consonant_length":null,"vowel":"pau","vowel_length":0.39}},
      {"moras":[
        {"text":"マ","consonant":"m","consonant_length":0.04,"vowel":"a","vowel_length":0.11},
        {"text":"ッ","consonant":null,"consonant_length":null,"vowel":"cl","vowel_length":0.14},
        {"text":"テ","consonant":"t","consonant_length":0.04,"vowel":"e","vowel_length":0.22}],
       "pause_mora":null}]}
    """;

  @Test
  void followsMorasAndStretchesToTheRealAudio() {
    var query = new JsonMapper().readTree(QUERY);
    // Nominal length is 1.68 s; pretend the engine produced 3.36 s.
    var cues = MouthTimeline.from(query, 3360);
    assertThat(cues)
      .extracting(MouthCue::shape)
      .containsExactly("closed", "o", "closed", "o", "closed", "a", "closed", "e", "closed");
    assertThat(cues.get(0).startMs()).isZero();
    assertThat(cues.get(cues.size() - 1).endMs()).isEqualTo(3360);
    // Pre-phoneme 0.1 s doubled; the pause, the m-consonant and the cl merge into closed runs.
    assertThat(cues.get(0).endMs()).isEqualTo(200);
    for (int i = 1; i < cues.size(); i++) assertThat(cues.get(i).startMs()).isEqualTo(
      cues.get(i - 1).endMs()
    );
  }

  @Test
  void readsWavDuration() {
    assertThat(MouthTimeline.wavDurationMs(StubSynthesizer.silence(1500))).isEqualTo(1500);
    assertThat(MouthTimeline.wavDurationMs(new byte[10])).isZero();
  }
}
