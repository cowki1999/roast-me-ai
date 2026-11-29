package jp.roastme.voice;

import java.time.Duration;
import jp.roastme.domain.SpeechSynthesizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Chooses the speech engine: none (text only), stub (silent), or voicevox. */
@Configuration
public class VoiceConfig {

  @Bean
  SpeechSynthesizer speechSynthesizer(
    @Value("${app.voice.provider:none}") String provider,
    @Value("${app.voice.voicevox-url}") String voicevoxUrl,
    @Value("${app.voice.timeout-seconds}") long timeoutSeconds
  ) {
    return switch (provider) {
      case "none" -> new SpeechSynthesizer() {
        @Override
        public boolean enabled() {
          return false;
        }

        @Override
        public Speech synthesize(String text, int style) {
          throw new SpeechException("No speech engine is configured", null);
        }
      };
      case "stub" -> new StubSynthesizer();
      case "voicevox" -> new VoicevoxSynthesizer(
        voicevoxUrl,
        Duration.ofSeconds(timeoutSeconds)
      );
      default -> throw new IllegalStateException(
        "Unknown VOICE_PROVIDER: " + provider + " (expected none, stub or voicevox)"
      );
    };
  }
}
