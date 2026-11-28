package jp.roastme.safety;

import jp.roastme.domain.RiskDetector;
import jp.roastme.settings.SettingsService;
import org.springframework.stereotype.Service;

/** Pauses roasting when the owner writes something seriously concerning. */
@Service
public class SafetyService {

  private final RiskDetector detector = new RiskDetector();
  private final SettingsService settings;

  public SafetyService(SettingsService settings) {
    this.settings = settings;
  }

  public void screen(String text) {
    if (detector.serious(text)) settings.autoPause();
  }
}
