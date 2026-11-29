package jp.roastme.voice;

import java.net.http.HttpClient;
import java.time.Duration;
import jp.roastme.domain.SpeechSynthesizer;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Local VOICEVOX Engine over its HTTP API (audio_query, then synthesis). */
public class VoicevoxSynthesizer implements SpeechSynthesizer {

  private final RestClient http;
  private final JsonMapper json = new JsonMapper();

  public VoicevoxSynthesizer(String baseUrl, Duration timeout) {
    var factory = new JdkClientHttpRequestFactory(
      HttpClient.newBuilder().connectTimeout(timeout).build()
    );
    factory.setReadTimeout(timeout);
    this.http = RestClient.builder()
      .baseUrl(baseUrl)
      .requestFactory(factory)
      .build();
  }

  @Override
  public boolean enabled() {
    return true;
  }

  @Override
  public Speech synthesize(String text, int style) {
    try {
      String query = http
        .post()
        .uri(u ->
          u
            .path("/audio_query")
            .queryParam("speaker", style)
            .queryParam("text", text)
            .build()
        )
        .retrieve()
        .body(String.class);
      byte[] wav = http
        .post()
        .uri(u -> u.path("/synthesis").queryParam("speaker", style).build())
        .contentType(MediaType.APPLICATION_JSON)
        .body(query)
        .retrieve()
        .body(byte[].class);
      if (wav == null || query == null) throw new SpeechException(
        "VOICEVOX returned an empty response",
        null
      );
      long ms = MouthTimeline.wavDurationMs(wav);
      return new Speech(wav, ms, MouthTimeline.from(json.readTree(query), ms));
    } catch (RestClientException | JacksonException e) {
      throw new SpeechException("VOICEVOX synthesis failed", e);
    }
  }
}
