package com.kholodilin.collector;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.architecture.ExecutableTests;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/**
 * Architecture of collector <em>test</em> sources: packages mirror production layers under {@code
 * com.kholodilin.collector}. Violations are fixed by moving tests; there are no ignored
 * dependencies, frozen rules or empty-should escapes.
 *
 * <p>Production {@code util} holds pure helpers (e.g. {@code ScopedIdempotency}); tests do not
 * mirror a {@code support} package. Shared test bases sit in the layer they serve, and {@code
 * architecture} holds ArchUnit helpers only. Executable suites are detected by JUnit annotations
 * (including composed and inherited ones), not by class-name suffix.
 */
@AnalyzeClasses(
    packages = "com.kholodilin.collector",
    importOptions = ImportOption.OnlyIncludeTests.class)
class CollectorTestArchitectureTest {
  private static final String ROOT = "com.kholodilin.collector";
  private static final String CONTROLLER = ROOT + ".controller..";
  private static final String SERVICE = ROOT + ".service..";
  private static final String REPOSITORY = ROOT + ".repository..";
  private static final String INTEGRATION = ROOT + ".integration..";
  private static final String MODEL = ROOT + ".model..";
  private static final String CONFIGURATION = ROOT + ".configuration..";
  private static final String SECURITY = ROOT + ".security..";
  private static final String LOGGING = ROOT + ".logging..";
  private static final String UTIL = ROOT + ".util..";
  private static final String ARCHITECTURE = ROOT + ".architecture..";

  @ArchTest
  static final ArchRule testsLiveInKnownLayers =
      classes()
          .that()
          .resideOutsideOfPackage(ROOT)
          .should()
          .resideInAnyPackage(
              CONTROLLER,
              SERVICE,
              REPOSITORY,
              INTEGRATION,
              MODEL,
              CONFIGURATION,
              SECURITY,
              LOGGING,
              UTIL,
              ARCHITECTURE)
          .because(
              "collector tests sit under the same layer packages as production, plus ArchUnit"
                  + " helpers");

  @ArchTest
  static final ArchRule executableSuitesLiveInLayerPackages = executableSuitesLiveInLayers(ROOT);

  @ArchTest
  static final ArchRule rootHoldsOnlyArchitectureGuards =
      classes()
          .that()
          .resideInAPackage(ROOT)
          .should()
          .haveSimpleName("CollectorArchitectureTest")
          .orShould()
          .haveSimpleName("CollectorTestArchitectureTest")
          .because("the test root package holds architecture guards only");

  @ArchTest
  static final ArchRule controllerTestsDoNotDependOnRepository =
      noClasses()
          .that()
          .resideInAPackage(CONTROLLER)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(REPOSITORY)
          .because("controller tests reach persistence only through services");

  @ArchTest
  static final ArchRule integrationTestsDoNotDependOnRepository =
      noClasses()
          .that()
          .resideInAPackage(INTEGRATION)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(REPOSITORY)
          .because("integration tests mirror production: no repository coupling");

  @ArchTest
  static final ArchRule integrationTestsDoNotDependOnService =
      noClasses()
          .that()
          .resideInAPackage(INTEGRATION)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(SERVICE)
          .because("integration tests mirror production: no service callback");

  @ArchTest
  static final ArchRule modelTestsDoNotDependOnUpperLayers =
      noClasses()
          .that()
          .resideInAPackage(MODEL)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(CONTROLLER, SERVICE, REPOSITORY, INTEGRATION, SECURITY, LOGGING)
          .because("model tests stay on plain model types");

  @ArchTest
  static final ArchRule repositoryTestsDoNotDependOnServices =
      noClasses()
          .that()
          .resideInAPackage(REPOSITORY)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(SERVICE)
          .because("repository tests never depend upward on service");

  static ArchRule executableSuitesLiveInLayers(String root) {
    return classes()
        .that(ExecutableTests.containExecutableTests())
        .should()
        .resideInAnyPackage(
            root,
            root + ".controller..",
            root + ".service..",
            root + ".repository..",
            root + ".integration..",
            root + ".model..",
            root + ".configuration..",
            root + ".security..",
            root + ".logging..",
            root + ".util..")
        .because(
            "executable suites mirror production layers (or are root architecture guards);"
                + " architecture packages never host business suites")
        .allowEmptyShould(false);
  }

  /** Effectiveness: misplaced suites are caught by annotation, layered suites pass. */
  @Test
  void executableSuiteRuleRejectsMisplacedSuitesAndAllowsLayeredOnes() {
    String fixtures = "com.kholodilin.archfixtures.collector";
    JavaClasses all = new ClassFileImporter().importPackages(fixtures);
    assertThatThrownBy(() -> executableSuitesLiveInLayers(fixtures).check(all))
        .isInstanceOf(AssertionError.class)
        .hasMessageContainingAll(
            fixtures + ".support.MisplacedSuiteFixture",
            fixtures + ".architecture.MisplacedParameterizedSuiteFixture")
        .hasMessageNotContaining("LayeredSuiteFixture")
        .hasMessageNotContaining("SupportBaseFixture");

    JavaClasses layered = new ClassFileImporter().importPackages(fixtures + ".service");
    assertThatCode(() -> executableSuitesLiveInLayers(fixtures).check(layered))
        .doesNotThrowAnyException();
  }
}
