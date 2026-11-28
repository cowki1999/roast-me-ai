package jp.roastme.shared;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** Small helpers for row access and input validation. */
public final class Rows {

  private Rows() {}

  public static Map<String, Object> m(Object... pairs) {
    Map<String, Object> m = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) m.put(
      (String) pairs[i],
      pairs[i + 1]
    );
    return m;
  }

  public static Map<String, Object> one(
    JdbcTemplate db,
    String sql,
    Object... args
  ) {
    var rows = db.queryForList(sql, args);
    if (rows.isEmpty()) throw new ApiException(
      404,
      "RESOURCE_NOT_FOUND",
      "対象が見つかりません。"
    );
    return rows.get(0);
  }

  public static String text(String value, int max, boolean required) {
    String n = value == null ? "" : value.strip();
    if (
      n.codePointCount(0, n.length()) > max || (required && n.isEmpty())
    ) throw new ApiException(
      400,
      "VALIDATION_ERROR",
      "必須項目と文字数を確認してください。"
    );
    return n;
  }

  public static String allowed(String value, Set<String> choices) {
    if (value == null || !choices.contains(value)) throw new ApiException(
      400,
      "VALIDATION_ERROR",
      "選択値が不正です。"
    );
    return value;
  }
}
