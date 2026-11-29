package jp.roastme.api;

import static jp.roastme.shared.Rows.m;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.UUID;
import jp.roastme.voice.VoiceService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/roasts/{id}")
public class VoiceController {

  private final VoiceService voice;

  public VoiceController(VoiceService voice) {
    this.voice = voice;
  }

  /** Synthesizes on first call; returns timing for the avatar's mouth. */
  @ApiResponse(
    responseCode = "200",
    content = @Content(schema = @Schema(implementation = Views.Speech.class))
  )
  @GetMapping("/speech")
  Object speech(@PathVariable UUID id) {
    var audio = voice.audio(id);
    return m(
      "audioUrl",
      "/api/proxy/roasts/" + id + "/audio",
      "durationMs",
      audio.durationMs(),
      "mouth",
      audio.mouth(),
      "creditText",
      voice.status().get("creditText")
    );
  }

  @GetMapping("/audio")
  ResponseEntity<Resource> audio(@PathVariable UUID id) {
    return ResponseEntity.ok()
      .cacheControl(CacheControl.noStore())
      .contentType(MediaType.parseMediaType("audio/wav"))
      .body(new ByteArrayResource(voice.audio(id).wav()));
  }
}
