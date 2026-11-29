package jp.roastme.api;

import static jp.roastme.shared.Rows.m;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jp.roastme.voice.VoiceService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** A fixed line in the rival's voice, for checking the avatar on its own. */
@RestController
@RequestMapping("/api/v1/voice/sample")
public class VoiceSampleController {

  private final VoiceService voice;

  public VoiceSampleController(VoiceService voice) {
    this.voice = voice;
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(schema = @Schema(implementation = Views.SampleSpeech.class))
  )
  @GetMapping
  Object speech() {
    var audio = voice.sample();
    return m(
      "text",
      VoiceService.SAMPLE_LINE,
      "audioUrl",
      "/api/proxy/voice/sample/audio",
      "durationMs",
      audio.durationMs(),
      "mouth",
      audio.mouth(),
      "creditText",
      voice.status().get("creditText")
    );
  }

  @GetMapping("/audio")
  ResponseEntity<Resource> audio() {
    return ResponseEntity.ok()
      .cacheControl(CacheControl.noStore())
      .contentType(MediaType.parseMediaType("audio/wav"))
      .body(new ByteArrayResource(voice.sample().wav()));
  }
}
