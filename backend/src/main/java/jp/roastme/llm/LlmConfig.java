package jp.roastme.llm;

import jp.roastme.domain.RoastWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Chooses the roast generator: none (templates only) or the local stub. */
@Configuration
public class LlmConfig {

  @Bean
  RoastWriter roastWriter(@Value("${app.llm.provider:none}") String provider) {
    return switch (provider) {
      case "none" -> new DisabledRoastWriter();
      case "stub" -> new StubRoastWriter();
      default -> throw new IllegalStateException(
        "Unknown LLM_PROVIDER: " + provider + " (expected none or stub)"
      );
    };
  }

  static final class DisabledRoastWriter implements RoastWriter {

    @Override
    public boolean enabled() {
      return false;
    }

    @Override
    public Attempt write(Brief brief) {
      throw new IllegalStateException("No roast writer is configured");
    }
  }
}
