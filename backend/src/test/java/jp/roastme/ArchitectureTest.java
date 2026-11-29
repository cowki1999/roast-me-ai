package jp.roastme;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class ArchitectureTest {

  @Test
  void domainDoesNotDependOnFrameworkOrOuterLayers() {
    noClasses()
      .that()
      .resideInAPackage("..domain..")
      .should()
      .dependOnClassesThat()
      .resideInAnyPackage(
        "org.springframework..",
        "jp.roastme.api..",
        "jp.roastme.shared..",
        "jp.roastme.goal..",
        "jp.roastme.progress..",
        "jp.roastme.roast..",
        "jp.roastme.safety..",
        "jp.roastme.settings..",
        "jp.roastme.timeline..",
        "jp.roastme.llm..",
        "jp.roastme.budget..",
        "jp.roastme.voice.."
      )
      .check(new ClassFileImporter().importPackages("jp.roastme"));
  }

  @Test
  void featurePackagesHaveNoCycles() {
    com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices()
      .matching("jp.roastme.(*)..")
      .should()
      .beFreeOfCycles()
      .check(new ClassFileImporter().importPackages("jp.roastme"));
  }
}
