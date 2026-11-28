package jp.roastme.shared;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** The single owner of this app. All writes serialize on the owner row. */
public final class Owner {

  public static final UUID ID = UUID.fromString(
    "00000000-0000-0000-0000-000000000001"
  );

  private Owner() {}

  public static void lock(JdbcTemplate db) {
    db.queryForObject(
      "SELECT id FROM users WHERE id=? FOR UPDATE",
      UUID.class,
      ID
    );
  }
}
