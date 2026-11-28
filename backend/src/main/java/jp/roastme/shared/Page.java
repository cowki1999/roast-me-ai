package jp.roastme.shared;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Keyset pagination over (created_at DESC, id DESC). */
public record Page(Timestamp at, UUID id, int limit) {
  public static Page of(String cursor, int limit) {
    if (limit < 1 || limit > 100) throw new ApiException(
      400,
      "VALIDATION_ERROR",
      "取得件数は1〜100です。"
    );
    if (cursor == null) return new Page(
      Timestamp.from(Instant.parse("9999-01-01T00:00:00Z")),
      new UUID(-1, -1),
      limit
    );
    try {
      String[] p = new String(
        Base64.getUrlDecoder().decode(cursor),
        StandardCharsets.UTF_8
      ).split("\\|", -1);
      return new Page(
        Timestamp.from(Instant.parse(p[0])),
        UUID.fromString(p[1]),
        limit
      );
    } catch (RuntimeException e) {
      throw new ApiException(400, "VALIDATION_ERROR", "ページ指定が不正です。");
    }
  }

  /** Rows fetched with LIMIT limit+1, trimmed to the page. */
  public record Slice(List<Map<String, Object>> rows, String nextCursor) {}

  public Slice slice(List<Map<String, Object>> fetched) {
    if (fetched.size() <= limit) return new Slice(fetched, null);
    var rows = new ArrayList<>(fetched.subList(0, limit));
    var last = rows.get(limit - 1);
    String next = Base64.getUrlEncoder()
      .withoutPadding()
      .encodeToString(
        (((Timestamp) last.get("created_at")).toInstant() + "|" + last.get("id"))
          .getBytes(StandardCharsets.UTF_8)
      );
    return new Slice(rows, next);
  }
}
