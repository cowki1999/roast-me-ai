package jp.roastme.voice;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import jp.roastme.domain.SpeechSynthesizer;

/**
 * Silent stand-in for the TTS engine: 120 ms per character of silence with
 * cycling mouth shapes. No external process. Enabled with VOICE_PROVIDER=stub.
 */
public class StubSynthesizer implements SpeechSynthesizer {

  static final int RATE = 24_000;
  static final long MS_PER_CHAR = 120;

  @Override
  public boolean enabled() {
    return true;
  }

  @Override
  public Speech synthesize(String text, int style) {
    int chars = text.codePointCount(0, text.length());
    long ms = Math.max(1, chars) * MS_PER_CHAR;
    var mouth = new ArrayList<MouthCue>();
    String[] shapes = { "a", "i", "u", "e", "o", "closed" };
    for (int i = 0; i < chars; i++) mouth.add(
      new MouthCue(shapes[i % shapes.length], i * MS_PER_CHAR, (i + 1) * MS_PER_CHAR)
    );
    return new Speech(silence(ms), ms, mouth);
  }

  static byte[] silence(long ms) {
    int dataBytes = (int) (RATE * ms / 1000) * 2;
    var out = new ByteArrayOutputStream(44 + dataBytes);
    writeAscii(out, "RIFF");
    le32(out, 36 + dataBytes);
    writeAscii(out, "WAVEfmt ");
    le32(out, 16);
    le16(out, 1); // PCM
    le16(out, 1); // mono
    le32(out, RATE);
    le32(out, RATE * 2);
    le16(out, 2);
    le16(out, 16);
    writeAscii(out, "data");
    le32(out, dataBytes);
    out.write(new byte[dataBytes], 0, dataBytes);
    return out.toByteArray();
  }

  private static void writeAscii(ByteArrayOutputStream out, String s) {
    for (char c : s.toCharArray()) out.write(c);
  }

  private static void le16(ByteArrayOutputStream out, int v) {
    out.write(v & 0xff);
    out.write((v >> 8) & 0xff);
  }

  private static void le32(ByteArrayOutputStream out, int v) {
    le16(out, v & 0xffff);
    le16(out, (v >>> 16) & 0xffff);
  }
}
