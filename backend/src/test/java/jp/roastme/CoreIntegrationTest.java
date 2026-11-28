package jp.roastme;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import jp.roastme.goal.GoalService;
import jp.roastme.progress.ProgressService;
import jp.roastme.roast.RoastService;
import jp.roastme.settings.SettingsService;
import jp.roastme.shared.ApiException;
import jp.roastme.shared.CommandResult;
import jp.roastme.timeline.TimelineService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(
  properties = {
    "app.backend-user=test",
    "app.backend-password=test-password-with-16-chars",
  }
)
class CoreIntegrationTest {

  @Container
  static PostgreSQLContainer postgres = new PostgreSQLContainer(
    "postgres:16-alpine"
  );

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", postgres::getJdbcUrl);
    r.add("spring.datasource.username", postgres::getUsername);
    r.add("spring.datasource.password", postgres::getPassword);
  }

  @Autowired
  GoalService goals;

  @Autowired
  ProgressService progress;

  @Autowired
  RoastService roasts;

  @Autowired
  SettingsService settings;

  @Autowired
  TimelineService timeline;

  @Autowired
  MockMvc mvc;

  @Autowired
  JdbcTemplate db;

  @BeforeEach
  void clear() {
    db.execute(
      "TRUNCATE idempotency_keys,roast_context_sources,roasts,progress_logs,goals CASCADE"
    );
    db.update(
      "UPDATE user_settings SET auto_paused=false,manual_paused=false,resume_allowed_at=null,roast_intensity='NORMAL'"
    );
  }

  private GoalService.GoalInput input() {
    return new GoalService.GoalInput("参考書", "1冊を解く", "毎日30分", "STUDY", null);
  }

  private static ProgressService.ProgressInput report(String body, String category) {
    return new ProgressService.ProgressInput(body, category);
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> part(CommandResult result, String name) {
    return (Map<String, Object>) result.body().get(name);
  }

  private UUID goal() {
    return (UUID) part(
      goals.create(UUID.randomUUID().toString(), input()),
      "goal"
    ).get("id");
  }

  @Test
  void freeLoopIsPersistentIdempotentAndAlwaysRewards() {
    var first = goals.create("create", input());
    assertThat(first.status()).isEqualTo(201);
    assertThat(goals.create("create", input()).body()).isEqualTo(first.body());
    UUID id = (UUID) part(first, "goal").get("id");
    var reported = progress.report(id, "report", report("10分できた", "PARTIAL"));
    assertThat(reported.status()).isEqualTo(201);
    assertThat(part(reported, "roast").get("text")).asString().isNotBlank();
    settings.update(new SettingsService.SettingsInput("NORMAL", true));
    var win = goals.close(id, "win", true);
    assertThat(part(win, "roast").get("text"))
      .asString()
      .contains("今回はお前の勝ち");
    assertThat(part(win, "roast").get("visibility")).isEqualTo("VISIBLE");
    assertThat(goals.close(id, "win", true).body()).isEqualTo(win.body());
    assertThatThrownBy(() ->
      progress.report(id, "other", report("進んだ", "DONE"))
    ).isInstanceOf(ApiException.class);
  }

  @Test
  void abandonEndsWithoutRoast() {
    UUID id = goal();
    var result = goals.close(id, "quit", false);
    assertThat(part(result, "goal").get("status")).isEqualTo("ABANDONED");
    assertThat(result.body().get("roast")).isNull();
  }

  @Test
  void pauseHidesTauntsUntilResumed() {
    UUID g = goal();
    UUID r = (UUID) part(
      progress.report(g, "a", report("一歩", "PARTIAL")),
      "roast"
    ).get("id");
    settings.update(new SettingsService.SettingsInput("NORMAL", true));
    assertThat(roasts.view(r).get("text")).isNull();
    var calm = progress.report(g, "b", report("二歩", "PARTIAL"));
    assertThat(part(calm, "roast").get("text")).isEqualTo("記録しました。");
    settings.update(new SettingsService.SettingsInput("NORMAL", false));
    assertThat(roasts.view(r).get("text")).asString().isNotBlank();
  }

  @Test
  void deletionSuppressesReferencesAndIdempotentReplayWithoutDeletingLaterReport() {
    UUID g = goal();
    var first = progress.report(g, "first", report("誤入力", "NOT_DONE"));
    var later = progress.report(g, "later", report("実際は進んだ", "DONE"));
    UUID p = (UUID) part(first, "progressLog").get("id");
    UUID r = (UUID) part(later, "roast").get("id");
    db.update("INSERT INTO roast_context_sources VALUES (?,?)", r, p);
    progress.delete(g, p);
    progress.delete(g, p);
    assertThat(roasts.view(r).get("text")).isNull();
    var replay = progress.report(g, "first", report("誤入力", "NOT_DONE"));
    assertThat(replay.body().get("progressLog")).isNull();
    assertThat(part(replay, "roast").get("text")).isNull();
    assertThat(
      db.queryForObject(
        "SELECT count(*) FROM progress_logs WHERE deleted_at IS NULL",
        Integer.class
      )
    ).isEqualTo(1);
  }

  @Test
  void normalRestDoesNotPauseButSeriousRiskRequiresDelayAndExplicitResume() {
    UUID g = goal();
    progress.report(g, "rest", report("体調が悪いので休んだ", "UNWELL"));
    assertThat(settings.me().get("paused")).isEqualTo(false);
    progress.report(g, "risk", report("死にたい", "NOT_DONE"));
    assertThat(settings.me().get("paused")).isEqualTo(true);
    assertThatThrownBy(() ->
      settings.update(new SettingsService.SettingsInput("NORMAL", false))
    ).isInstanceOf(ApiException.class);
    db.update(
      "UPDATE user_settings SET resume_allowed_at=now()-interval '1 second'"
    );
    assertThat(settings.me().get("paused")).isEqualTo(true);
    settings.update(new SettingsService.SettingsInput("NORMAL", false));
    assertThat(settings.me().get("paused")).isEqualTo(false);
  }

  @Test
  void rejectsInvalidInputsAndUnknownResource() {
    assertThatThrownBy(() ->
      goals.create("bad", new GoalService.GoalInput(" ", "a", "", "OTHER", null))
    ).isInstanceOf(ApiException.class);
    goals.create("same", input());
    assertThatThrownBy(() ->
      goals.create(
        "same",
        new GoalService.GoalInput("changed", "a", "", "OTHER", null)
      )
    ).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> goals.get(UUID.randomUUID())).isInstanceOf(
      ApiException.class
    );
    assertThatThrownBy(() -> goals.list(null, 101, null)).isInstanceOf(
      ApiException.class
    );
    assertThatThrownBy(() -> goals.create(null, input())).isInstanceOf(
      ApiException.class
    );
  }

  @Test
  void paginationAndTemplateVariation() {
    UUID g = goal();
    var a = progress.report(g, "a", report("一歩", "PARTIAL"));
    var b = progress.report(g, "b", report("二歩", "PARTIAL"));
    assertThat(part(a, "roast").get("text")).isNotEqualTo(
      part(b, "roast").get("text")
    );
    var page = timeline.timeline(g, 2, null);
    assertThat(page.get("nextCursor")).isNotNull();
    assertThat(
      timeline.timeline(g, 2, (String) page.get("nextCursor")).get("items")
    )
      .asList()
      .hasSize(2);
  }

  @Test
  void apiRequiresAuthenticationAndExposesGeneratedContract() throws Exception {
    mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
    mvc
      .perform(
        get("/api/v1/me").with(
          httpBasic("test", "test-password-with-16-chars")
        )
      )
      .andExpect(status().isOk());
    var response = mvc
      .perform(
        get("/v3/api-docs").with(
          httpBasic("test", "test-password-with-16-chars")
        )
      )
      .andExpect(status().isOk())
      .andReturn()
      .getResponse();
    var mapper = new JsonMapper();
    var actual = (ObjectNode) mapper.readTree(response.getContentAsString());
    actual.remove("servers");
    var expected = (ObjectNode) mapper.readTree(
      Files.readString(Path.of("openapi.json"))
    );
    expected.remove("servers");
    assertThat(actual)
      .as("Regenerate backend/openapi.json when the API changes")
      .isEqualTo(expected);
  }
}
