package com.kholodilin.repogrowth;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Architecture of backend <em>test</em> sources: packages mirror production functional areas and
 * nested layers ({@code controller}/{@code service}/{@code repository}/…), with {@code support} for
 * shared test fixtures only. Violations are fixed by moving tests; there are no ignored
 * dependencies, frozen rules or empty-should escapes.
 */
@AnalyzeClasses(
    packages = "com.kholodilin.repogrowth",
    importOptions = ImportOption.OnlyIncludeTests.class)
class BackendTestArchitectureTest {
  private static final String ROOT = "com.kholodilin.repogrowth";
  private static final String CONTROLLER = "..controller..";
  private static final String SERVICE = "..service..";
  private static final String REPOSITORY = "..repository..";
  private static final String INTEGRATION = "..integration..";
  private static final String MODEL = "..model..";
  private static final String CONFIGURATION = "..configuration..";
  private static final String CONFIG = "..config..";
  private static final String SECURITY = "..security..";
  private static final String LOGGING = "..logging..";
  private static final String API = ROOT + ".common.api..";
  private static final String SUPPORT = ROOT + ".support..";

  @ArchTest
  static final ArchRule testsLiveInKnownFunctionalAreas =
      classes()
          .should()
          .resideInAnyPackage(
              ROOT,
              ROOT + ".administration..",
              ROOT + ".catalog..",
              ROOT + ".collection..",
              ROOT + ".common..",
              ROOT + ".credentials..",
              ROOT + ".events..",
              ROOT + ".identity..",
              ROOT + ".search..",
              ROOT + ".stats..",
              ROOT + ".topics..",
              ROOT + ".traffic..",
              ROOT + ".contract..",
              ROOT + ".architecture..",
              SUPPORT)
          .because(
              "test packages mirror production areas, plus support fixtures and cross-module"
                  + " contract suites");

  @ArchTest
  static final ArchRule testsLiveInLayerSupportOrRootGuards =
      classes()
          .that()
          .resideOutsideOfPackage(ROOT)
          .and()
          .resideOutsideOfPackage(SUPPORT)
          .and()
          .resideOutsideOfPackage(ROOT + ".contract..")
          .and()
          .resideOutsideOfPackage(ROOT + ".architecture..")
          .should()
          .resideInAnyPackage(
              CONTROLLER,
              SERVICE,
              REPOSITORY,
              INTEGRATION,
              MODEL,
              CONFIGURATION,
              CONFIG,
              SECURITY,
              LOGGING,
              API)
          .because(
              "unit/IT classes sit under controller|service|repository|integration|model|"
                  + "configuration|config|security|logging|common.api");

  @ArchTest
  static final ArchRule rootHoldsOnlyArchitectureAndRuntimeGuards =
      classes()
          .that()
          .resideInAPackage(ROOT)
          .should()
          .haveSimpleName("BackendArchitectureTest")
          .orShould()
          .haveSimpleName("BackendTestArchitectureTest")
          .orShould()
          .haveSimpleName("RuntimeRolesTest")
          .because("the test root package holds architecture and classpath guards only");

  @ArchTest
  static final ArchRule controllerTestsDoNotDependOnRepository =
      noClasses()
          .that()
          .resideInAPackage(CONTROLLER)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(REPOSITORY)
          .because("controller tests reach persistence only through services, like production");

  @ArchTest
  static final ArchRule productionIntegrationAdapterTestsDoNotDependOnRepository =
      noClasses()
          .that()
          .resideInAPackage(INTEGRATION)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(REPOSITORY)
          .because("integration tests mirror production: no repository coupling");

  @ArchTest
  static final ArchRule productionIntegrationAdapterTestsDoNotDependOnService =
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
          .resideInAnyPackage(CONTROLLER, SERVICE, REPOSITORY, INTEGRATION, SECURITY, LOGGING, API)
          .because("model tests stay on plain model types");

  @ArchTest
  static final ArchRule commonNonApiTestsDoNotDependOnBusinessModules =
      noClasses()
          .that()
          .resideInAnyPackage(
              ROOT + ".common.model..",
              ROOT + ".common.config..",
              ROOT + ".common.logging..",
              ROOT + ".common.repository..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              ROOT + ".catalog..",
              ROOT + ".administration..",
              ROOT + ".traffic..",
              ROOT + ".stats..",
              ROOT + ".search..",
              ROOT + ".topics..",
              ROOT + ".events..",
              ROOT + ".collection..",
              ROOT + ".credentials..",
              ROOT + ".identity..")
          .because(
              "common model/config/logging/repository tests mirror production: no business-module"
                  + " coupling");

  @ArchTest
  static final ArchRule supportDoesNotDependOnControllers =
      noClasses()
          .that()
          .resideInAPackage(SUPPORT)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(CONTROLLER)
          .because("support holds fixtures and TestConfiguration, not controller suites");

  @ArchTest
  static final ArchRule supportDoesNotHostBusinessItSuites =
      noClasses()
          .that()
          .resideInAPackage(SUPPORT)
          .should()
          .haveSimpleNameEndingWith("IT")
          .because("cross-module IT suites live under contract, not support")
          .allowEmptyShould(false);
}
