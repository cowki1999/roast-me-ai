package jp.roastme;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import jp.roastme.domain.RoastWriter;
import jp.roastme.domain.RoastWriter.Attempt;
import jp.roastme.domain.RoastWriter.Brief;
import jp.roastme.domain.RoastWriter.Draft;
import jp.roastme.domain.RoastWriter.Outcome;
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
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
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
    "app.voice.dir=build/test-audio",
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

  /** Scripted stand-in for the LLM; disabled unless a test turns it on. */
  static final class FakeWriter implements RoastWriter {

    boolean enabled;
    java.util.function.Function<Brief, Attempt> reply;
    final List<Brief> briefs = new ArrayList<>();

    @Override
    public boolean enabled() {
      return enabled;
    }

    @Override
    public Attempt write(Brief brief) {
      briefs.add(brief);
      return reply.apply(brief);
    }
  }

  /** Counts synthesis calls; disabled unless a test turns it on. */
  static final class FakeVoice implements jp.roastme.domain.SpeechSynthesizer {

    boolean enabled;
    int calls;
    final jp.roastme.voice.StubSynthesizer stub = new jp.roastme.voice.StubSynthesizer();

    @Override
    public boolean enabled() {
      return enabled;
    }

    @Override
    public Speech synthesize(String text, int style) {
      calls++;
      if (style == 666) throw new SpeechException("engine down", null);
      return stub.synthesize(text, style);
    }
  }

  @TestConfiguration
  static class Fakes {

    @Bean
    @Primary
    FakeVoice fakeVoice() {
      return new FakeVoice();
    }

    @Bean
    @Primary
    FakeWriter fakeRoastWriter() {
      return new FakeWriter();
    }
  }

  static Attempt ok(String text, String emotion, String safety) {
    return new Attempt(
      Outcome.OK,
      new Draft(text, emotion, safety),
      "fake-model",
      "test-v1",
      1000,
      200,
      false,
      5,
      null
    );
  }

  @Autowired
  FakeWriter writer;

  @Autowired
  FakeVoice voiceEngine;

  @Autowired
  jp.roastme.voice.VoiceService voice;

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
      "TRUNCATE idempotency_keys,roast_context_sources,roasts,progress_logs,goals,llm_calls CASCADE"
    );
    writer.enabled = false;
    writer.reply = brief -> ok("「" + brief.body() + "」か。次も見せてみろよ。", "smug", "OK");
    writer.briefs.clear();
    voiceEngine.enabled = false;
    voiceEngine.calls = 0;
    db.update("DELETE FROM roast_audio");
    db.update(
      "INSERT INTO voices(id,name,credit_text,is_active,engine,engine_style_id) VALUES ('test-voice','テスト','VOICEVOX:テスト',true,'voicevox',1) ON CONFLICT (id) DO UPDATE SET engine_style_id=1"
    );
    db.update("UPDATE personas SET default_voice_id='test-voice' WHERE id='rival'");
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

  private UUID reportRoast(UUID goal, String body, String category) {
    return (UUID) part(
      progress.report(goal, UUID.randomUUID().toString(), report(body, category)),
      "roast"
    ).get("id");
  }

  private Map<String, Object> roastRow(UUID id) {
    return db.queryForMap("SELECT * FROM roasts WHERE id=?", id);
  }

  @Test
  void generatedReplyUsesRecentContextAndRecordsCost() {
    writer.enabled = true;
    UUID g = goal();
    reportRoast(g, "1日目", "DONE");
    reportRoast(g, "2日目", "PARTIAL");
    reportRoast(g, "3日目", "NOT_DONE");
    UUID last = reportRoast(g, "4日目は30分", "PARTIAL");
    var brief = writer.briefs.get(3);
    assertThat(brief.rivalName()).isEqualTo("啓太");
    assertThat(((Map<?, ?>) settings.me().get("persona")).get("name")).isEqualTo("啓太");
    assertThat(brief.body()).isEqualTo("4日目は30分");
    assertThat(brief.goalTitle()).isEqualTo("参考書");
    assertThat(brief.recentReports())
      .extracting(RoastWriter.Report::body)
      .containsExactly("3日目", "2日目", "1日目");
    assertThat(brief.recentRemarks())
      .hasSize(2)
      .allMatch(r -> r.contains("日目"));
    var view = roasts.view(last);
    assertThat(view.get("text")).isEqualTo("「4日目は30分」か。次も見せてみろよ。");
    assertThat(view.get("emotion")).isEqualTo("smug");
    var row = roastRow(last);
    assertThat(row.get("provider")).isEqualTo("fake-model");
    assertThat(row.get("prompt_version")).isEqualTo("test-v1");
    assertThat(
      db.queryForObject(
        "SELECT count(*) FROM roast_context_sources WHERE roast_id=?",
        Integer.class,
        last
      )
    ).isEqualTo(4);
    // 1000 input * $0.10/M + 200 output * $0.50/M = 200 micro USD
    assertThat(
      db.queryForObject(
        "SELECT cost_micro_usd FROM llm_calls WHERE id=?",
        Long.class,
        row.get("llm_call_id")
      )
    ).isEqualTo(200L);
    assertThat(roasts.generation().get("monthlySpentMicroUsd")).isEqualTo(800L);
  }

  @Test
  void invalidRefusedAndFailedRepliesFallBackToTemplatesAndAreRecorded() {
    writer.enabled = true;
    UUID g = goal();
    writer.reply = b -> ok("いいね", "furious", "OK");
    UUID invalid = reportRoast(g, "一歩", "PARTIAL");
    writer.reply = b ->
      new Attempt(Outcome.REFUSED, null, "fake-model", "test-v1", 50, 0, false, 5, "refusal");
    UUID refused = reportRoast(g, "二歩", "PARTIAL");
    writer.reply = b -> {
      throw new IllegalStateException("network down");
    };
    UUID failed = reportRoast(g, "三歩", "PARTIAL");
    for (UUID id : List.of(invalid, refused, failed)) {
      var row = roastRow(id);
      assertThat(row.get("provider")).isEqualTo("template");
      assertThat(row.get("llm_call_id")).isNotNull();
      assertThat((String) row.get("template_id")).startsWith("PARTIAL:");
    }
    assertThat(
      db.queryForList("SELECT outcome FROM llm_calls ORDER BY created_at", String.class)
    ).containsExactly("INVALID", "REFUSED", "FAILED");
    assertThat(
      db.queryForObject(
        "SELECT cost_micro_usd FROM llm_calls WHERE outcome='FAILED'",
        Long.class
      )
    )
      .as("unknown usage books the configured upper bound")
      .isEqualTo(2000L);
  }

  @Test
  void exhaustedMonthlyBudgetSkipsGenerationUntilNextMonth() {
    writer.enabled = true;
    UUID g = goal();
    db.update(
      "INSERT INTO llm_calls VALUES (gen_random_uuid(),?,?,?,?,?,0,0,?,false,0,null,now()-interval '40 days')",
      UUID.fromString("00000000-0000-0000-0000-000000000001"),
      "PROGRESS_REPORTED",
      "fake-model",
      "test-v1",
      "OK",
      20_000_000L
    );
    reportRoast(g, "先月分は数えない", "DONE");
    assertThat(writer.briefs).hasSize(1);
    db.update(
      "INSERT INTO llm_calls VALUES (gen_random_uuid(),?,?,?,?,?,0,0,?,false,0,null,now())",
      UUID.fromString("00000000-0000-0000-0000-000000000001"),
      "PROGRESS_REPORTED",
      "fake-model",
      "test-v1",
      "OK",
      20_000_000L
    );
    UUID templated = reportRoast(g, "今月は上限", "DONE");
    assertThat(writer.briefs).hasSize(1);
    assertThat(roastRow(templated).get("provider")).isEqualTo("template");
    assertThat(roastRow(templated).get("llm_call_id")).isNull();
  }

  @Test
  void safetyConcernPausesAndNeverShowsTheDraft() {
    writer.enabled = true;
    writer.reply = b -> ok("見せてはいけない本文", "calm", "CONCERN");
    UUID g = goal();
    UUID r = reportRoast(g, "もう全部やめたい", "NOT_DONE");
    assertThat(settings.me().get("paused")).isEqualTo(true);
    assertThat(
      ((Map<?, ?>) settings.me().get("safety")).get("autoPaused")
    ).isEqualTo(true);
    assertThat(roasts.view(r).get("text")).isEqualTo("記録しました。");
    assertThat(roastRow(r).get("safety_flag")).isEqualTo("CONCERN");
    assertThat(
      db.queryForObject(
        "SELECT count(*) FROM roasts WHERE body LIKE '%見せてはいけない%'",
        Integer.class
      )
    ).isZero();
  }

  @Test
  void pausedOrLocallyRiskyReportsNeverReachTheWriter() {
    writer.enabled = true;
    UUID g = goal();
    settings.update(new SettingsService.SettingsInput("NORMAL", true));
    reportRoast(g, "停止中の報告", "DONE");
    settings.update(new SettingsService.SettingsInput("NORMAL", false));
    reportRoast(g, "死にたい", "NOT_DONE");
    assertThat(writer.briefs).isEmpty();
    assertThat(db.queryForObject("SELECT count(*) FROM llm_calls", Integer.class))
      .isZero();
  }

  @Test
  void deletingAContextReportHidesGeneratedRepliesAndLeavesItOutOfLaterContext() {
    writer.enabled = true;
    UUID g = goal();
    UUID firstReport = (UUID) part(
      progress.report(g, "a", report("誤入力", "NOT_DONE")),
      "progressLog"
    ).get("id");
    UUID later = reportRoast(g, "実際は進んだ", "DONE");
    progress.delete(g, firstReport);
    assertThat(roasts.view(later).get("text")).isNull();
    reportRoast(g, "次の日", "DONE");
    var brief = writer.briefs.get(2);
    assertThat(brief.recentReports())
      .extracting(RoastWriter.Report::body)
      .containsExactly("実際は進んだ");
    assertThat(brief.recentRemarks()).noneMatch(r -> r.contains("実際は進んだ"));
    assertThat(db.queryForObject("SELECT count(*) FROM llm_calls", Integer.class))
      .as("costs stay after deletion")
      .isEqualTo(3);
  }

  @Test
  void speechIsSynthesizedOnceThenServedFromDisk() throws Exception {
    voiceEngine.enabled = true;
    UUID r = reportRoast(goal(), "10分だけ進んだ", "PARTIAL");
    var first = voice.audio(r);
    var second = voice.audio(r);
    assertThat(voiceEngine.calls).isEqualTo(1);
    assertThat(second.wav()).isEqualTo(first.wav());
    assertThat(second.mouth()).isEqualTo(first.mouth());
    assertThat(first.durationMs()).isPositive();
    assertThat(voice.status())
      .containsEntry("enabled", true)
      .containsEntry("creditText", "VOICEVOX:テスト");
    mvc
      .perform(
        get("/api/v1/roasts/" + r + "/audio").with(
          httpBasic("test", "test-password-with-16-chars")
        )
      )
      .andExpect(status().isOk())
      .andExpect(
        org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType("audio/wav")
      );
    // Losing the file (cleared data dir) synthesizes again instead of failing.
    java.nio.file.Files.delete(java.nio.file.Path.of("build/test-audio", r + ".wav"));
    voice.audio(r);
    assertThat(voiceEngine.calls).isEqualTo(2);
  }

  @Test
  void previewSampleIsSynthesizedOncePerVoice() {
    voiceEngine.enabled = true;
    var first = voice.sample();
    assertThat(voice.sample()).isSameAs(first);
    assertThat(first.mouth()).isNotEmpty();
    assertThat(voiceEngine.calls).isEqualTo(1);
  }

  @Test
  void hiddenRoastsHaveNoVoice() {
    voiceEngine.enabled = true;
    UUID g = goal();
    UUID p = (UUID) part(progress.report(g, "x", report("誤入力", "NOT_DONE")), "progressLog").get("id");
    UUID deleted = (UUID) db.queryForObject(
      "SELECT id FROM roasts WHERE progress_log_id=?",
      UUID.class,
      p
    );
    progress.delete(g, p);
    assertThatThrownBy(() -> voice.audio(deleted))
      .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status).isEqualTo(404));
    UUID taunt = reportRoast(g, "進んだ", "DONE");
    settings.update(new SettingsService.SettingsInput("NORMAL", true));
    assertThatThrownBy(() -> voice.audio(taunt))
      .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status).isEqualTo(404));
    assertThat(voiceEngine.calls).isZero();
  }

  @Test
  void withoutAnEngineOrVoiceTheRivalStaysTextOnly() {
    UUID r = reportRoast(goal(), "進んだ", "DONE");
    assertThat(voice.status()).containsEntry("enabled", false);
    assertThatThrownBy(() -> voice.audio(r))
      .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status).isEqualTo(503));
    voiceEngine.enabled = true;
    db.update("UPDATE voices SET engine_style_id=666 WHERE id='test-voice'");
    assertThatThrownBy(() -> voice.audio(r))
      .as("engine failure is a 503, nothing stored")
      .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status).isEqualTo(503));
    assertThat(db.queryForObject("SELECT count(*) FROM roast_audio", Integer.class)).isZero();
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
