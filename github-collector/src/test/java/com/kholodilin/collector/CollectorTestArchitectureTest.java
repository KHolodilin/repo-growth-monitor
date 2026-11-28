package com.kholodilin.collector;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Architecture of collector <em>test</em> sources: packages mirror production layers under {@code
 * com.kholodilin.collector}. Violations are fixed by moving tests; there are no ignored
 * dependencies, frozen rules or empty-should escapes.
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

  @ArchTest
  static final ArchRule testsLiveInKnownLayers =
      classes()
          .that()
          .resideOutsideOfPackage(ROOT)
          .should()
          .resideInAnyPackage(
              CONTROLLER, SERVICE, REPOSITORY, INTEGRATION, MODEL, CONFIGURATION, SECURITY, LOGGING)
          .because("collector tests sit under the same layer packages as production");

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
}
