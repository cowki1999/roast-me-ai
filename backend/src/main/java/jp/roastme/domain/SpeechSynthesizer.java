package jp.roastme.domain;

import java.util.List;

/** Port to the text-to-speech engine that gives the rival his voice. */
public interface SpeechSynthesizer {
  /** False when no engine is configured; the app stays text-only. */
  boolean enabled();

  /**
   * @param style engine-specific voice/style id (VOICEVOX speaker style)
   * @throws SpeechException when the engine is unreachable or fails
   */
  Speech synthesize(String text, int style);

  /** Mouth shape for a stretch of audio: a, i, u, e, o, or closed. */
  record MouthCue(String shape, long startMs, long endMs) {}

  record Speech(byte[] wav, long durationMs, List<MouthCue> mouth) {}

  final class SpeechException extends RuntimeException {

    public SpeechException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
