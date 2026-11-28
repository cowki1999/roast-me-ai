package jp.roastme.budget;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import jp.roastme.domain.RoastWriter.Attempt;
import jp.roastme.shared.Owner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * LLM spend: every attempt is recorded at its actual (or, when unknown, upper
 * bound) cost, and generation stops for the rest of the Japan-time month once
 * the monthly limit is reached.
 */
@Service
public class BudgetService {

  public record Snapshot(long monthlySpentMicroUsd, long monthlyLimitMicroUsd) {}

  private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");

  private final JdbcTemplate db;
  private final Clock clock;
  private final TransactionTemplate separate;
  private final long monthlyLimit;
  private final long inputPerMtok;
  private final long outputPerMtok;
  private final long unknownCallCost;

  public BudgetService(
    JdbcTemplate db,
    Clock clock,
    PlatformTransactionManager transactions,
    @Value("${app.llm.monthly-limit-micro-usd}") long monthlyLimit,
    @Value("${app.llm.input-micro-usd-per-mtok}") long inputPerMtok,
    @Value("${app.llm.output-micro-usd-per-mtok}") long outputPerMtok,
    @Value("${app.llm.unknown-call-micro-usd}") long unknownCallCost
  ) {
    this.db = db;
    this.clock = clock;
    this.separate = new TransactionTemplate(transactions);
    this.separate.setPropagationBehavior(
      TransactionDefinition.PROPAGATION_REQUIRES_NEW
    );
    this.monthlyLimit = monthlyLimit;
    this.inputPerMtok = inputPerMtok;
    this.outputPerMtok = outputPerMtok;
    this.unknownCallCost = unknownCallCost;
  }

  private Timestamp monthStart() {
    return Timestamp.from(
      LocalDate.now(clock.withZone(TOKYO))
        .withDayOfMonth(1)
        .atStartOfDay(TOKYO)
        .toInstant()
    );
  }

  public Snapshot snapshot() {
    Long spent = db.queryForObject(
      "SELECT COALESCE(sum(cost_micro_usd),0) FROM llm_calls WHERE user_id=? AND created_at>=?",
      Long.class,
      Owner.ID,
      monthStart()
    );
    return new Snapshot(spent, monthlyLimit);
  }

  public boolean allowsCall() {
    return snapshot().monthlySpentMicroUsd() < monthlyLimit;
  }

  long cost(Attempt a) {
    if (a.costUnknown()) return unknownCallCost;
    // Round up so many small calls never under-count.
    long micros = a.inputTokens() * inputPerMtok + a.outputTokens() * outputPerMtok;
    return (micros + 999_999) / 1_000_000;
  }

  /**
   * Records the attempt in its own transaction so the cost survives even if
   * the surrounding request rolls back.
   *
   * @param outcome OK, INVALID, REFUSED or FAILED (validation may turn OK into INVALID)
   */
  public UUID record(String purpose, Attempt a, String outcome) {
    UUID id = UUID.randomUUID();
    separate.executeWithoutResult(status ->
      db.update(
        "INSERT INTO llm_calls(id,user_id,purpose,model,prompt_version,outcome,input_tokens,output_tokens,cost_micro_usd,cost_estimated,latency_ms,error_code,created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
        id,
        Owner.ID,
        purpose,
        a.model(),
        a.promptVersion(),
        outcome,
        a.inputTokens(),
        a.outputTokens(),
        cost(a),
        a.costUnknown(),
        (int) Math.min(Integer.MAX_VALUE, Math.max(0, a.latencyMs())),
        a.errorCode(),
        Timestamp.from(clock.instant())
      )
    );
    return id;
  }
}
