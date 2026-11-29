package jp.roastme.voice;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Synthesized audio on local disk (not under build/, so `clean` keeps it). */
@Component
public class AudioStore {

  private final Path dir;

  public AudioStore(@Value("${app.voice.dir}") String dir) {
    this.dir = Path.of(dir).toAbsolutePath().normalize();
  }

  static String key(UUID roastId) {
    return roastId + ".wav";
  }

  private Path path(String key) {
    Path p = dir.resolve(key).normalize();
    if (!p.startsWith(dir)) throw new IllegalArgumentException("bad key");
    return p;
  }

  public String put(UUID roastId, byte[] wav) {
    String key = key(roastId);
    try {
      Files.createDirectories(dir);
      Path tmp = Files.createTempFile(dir, "audio", ".part");
      Files.write(tmp, wav);
      Files.move(
        tmp,
        path(key),
        StandardCopyOption.REPLACE_EXISTING,
        StandardCopyOption.ATOMIC_MOVE
      );
      return key;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Null when the file is gone (e.g. the data directory was cleared). */
  public byte[] get(String key) {
    try {
      Path p = path(key);
      return Files.exists(p) ? Files.readAllBytes(p) : null;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
