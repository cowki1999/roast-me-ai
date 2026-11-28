package jp.roastme.api;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.UUID;
import jp.roastme.roast.RoastService;
import jp.roastme.settings.SettingsService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class MeController {

  private final SettingsService settings;
  private final RoastService roasts;

  public MeController(SettingsService settings, RoastService roasts) {
    this.settings = settings;
    this.roasts = roasts;
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(schema = @Schema(implementation = Views.Me.class))
  )
  @GetMapping("/me")
  Object me() {
    return withGeneration(settings.me());
  }

  private Object withGeneration(java.util.Map<String, Object> me) {
    me.put("generation", roasts.generation());
    return me;
  }

  @GetMapping("/personas")
  Object personas() {
    return settings.personas();
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(schema = @Schema(implementation = Views.Me.class))
  )
  @PutMapping("/me/settings")
  Object update(@RequestBody SettingsService.SettingsInput in) {
    return withGeneration(settings.update(in));
  }

  @ApiResponse(
    responseCode = "200",
    content = @Content(schema = @Schema(implementation = Views.Roast.class))
  )
  @GetMapping("/roasts/{id}")
  Object roast(@PathVariable UUID id) {
    return roasts.view(id);
  }
}
