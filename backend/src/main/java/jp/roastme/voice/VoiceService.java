package jp.roastme.voice;

import static jp.roastme.shared.Rows.m;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jp.roastme.domain.SpeechSynthesizer;
import jp.roastme.domain.SpeechSynthesizer.MouthCue;
import jp.roastme.roast.RoastService;
import jp.roastme.shared.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The rival's spoken replies. Audio is synthesized on first playback with the
 * persona's voice, stored, and served again from disk. Hidden roasts (deleted
 * source, paused) have no audio, exactly like their text.
 */
@Service
public class VoiceService {

  public record Audio(byte[] wav, long durationMs, List<MouthCue> mouth) {}

  private final JdbcTemplate db;
  private final Clock clock;
  private final RoastService roasts;
  private final SpeechSynthesizer synthesizer;
  private final AudioStore store;
  private final JsonMapper json = new JsonMapper();
  private final java.util.concurrent.ConcurrentHashMap<Integer, Audio> samples =
    new java.util.concurrent.ConcurrentHashMap<>();

  /** Fixed line for the avatar preview, in Keita's voice. */
  public static final String SAMPLE_LINE =
    "10分はやったんだな。で、宣言の30分はどこに行った？ 俺はとっくに先に行ってるけどな。";

  public VoiceService(
    JdbcTemplate db,
    Clock clock,
    RoastService roasts,
    SpeechSynthesizer synthesizer,
    AudioStore store
  ) {
    this.db = db;
    this.clock = clock;
    this.roasts = roasts;
    this.synthesizer = synthesizer;
    this.store = store;
  }

  private Map<String, Object> rivalVoice() {
    var rows = db.queryForList(
      "SELECT v.* FROM personas p JOIN voices v ON v.id=p.default_voice_id WHERE p.id='rival'"
    );
    return rows.isEmpty() ? null : rows.get(0);
  }

  /** Whether the rival can speak now: an engine is configured and a voice chosen. */
  public Map<String, Object> status() {
    var voice = rivalVoice();
    boolean ready =
      synthesizer.enabled() &&
      voice != null &&
      voice.get("engine_style_id") != null;
    return m(
      "enabled",
      ready,
      "creditText",
      ready ? voice.get("credit_text") : null
    );
  }

  /** The preview line, synthesized once per voice and kept in memory. */
  public Audio sample() {
    var voice = rivalVoice();
    if (
      !synthesizer.enabled() ||
      voice == null ||
      voice.get("engine_style_id") == null
    ) throw new ApiException(
      503,
      "VOICE_UNAVAILABLE",
      "音声エンジンまたは声が設定されていません。"
    );
    int style = ((Number) voice.get("engine_style_id")).intValue();
    var cached = samples.get(style);
    if (cached != null) return cached;
    try {
      var speech = synthesizer.synthesize(SAMPLE_LINE, style);
      var audio = new Audio(speech.wav(), speech.durationMs(), speech.mouth());
      samples.put(style, audio);
      return audio;
    } catch (SpeechSynthesizer.SpeechException e) {
      throw new ApiException(
        503,
        "VOICE_UNAVAILABLE",
        "音声を作れませんでした。VOICEVOXが起動しているか確認してください。"
      );
    }
  }

  private static ApiException notFound() {
    return new ApiException(404, "RESOURCE_NOT_FOUND", "音声を取得できません。");
  }

  public Audio audio(UUID roastId) {
    var roast = roasts.view(roastId);
    if (!"VISIBLE".equals(roast.get("visibility"))) throw notFound();
    var stored = db.queryForList(
      "SELECT file_key,duration_ms,mouth::text AS mouth FROM roast_audio WHERE roast_id=?",
      roastId
    );
    if (!stored.isEmpty()) {
      var row = stored.get(0);
      byte[] wav = store.get((String) row.get("file_key"));
      if (wav != null) return new Audio(
        wav,
        ((Number) row.get("duration_ms")).longValue(),
        json.readValue((String) row.get("mouth"), new TypeReference<List<MouthCue>>() {})
      );
      // File lost (data dir cleared): synthesize again below.
      db.update("DELETE FROM roast_audio WHERE roast_id=?", roastId);
    }
    var voice = rivalVoice();
    if (
      !synthesizer.enabled() ||
      voice == null ||
      voice.get("engine_style_id") == null
    ) throw new ApiException(
      503,
      "VOICE_UNAVAILABLE",
      "音声エンジンまたは声が設定されていません。"
    );
    SpeechSynthesizer.Speech speech;
    try {
      speech = synthesizer.synthesize(
        (String) roast.get("text"),
        ((Number) voice.get("engine_style_id")).intValue()
      );
    } catch (SpeechSynthesizer.SpeechException e) {
      throw new ApiException(
        503,
        "VOICE_UNAVAILABLE",
        "音声を作れませんでした。VOICEVOXが起動しているか確認してください。"
      );
    }
    String key = store.put(roastId, speech.wav());
    db.update(
      "INSERT INTO roast_audio(roast_id,voice_id,file_key,duration_ms,mouth,created_at) VALUES (?,?,?,?,?::jsonb,?) ON CONFLICT (roast_id) DO NOTHING",
      roastId,
      voice.get("id"),
      key,
      (int) speech.durationMs(),
      json.writeValueAsString(speech.mouth()),
      Timestamp.from(clock.instant())
    );
    return new Audio(speech.wav(), speech.durationMs(), speech.mouth());
  }
}
