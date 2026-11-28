package com.kholodilin.repogrowth;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Classic layered architecture of the product backend, adapted from {@code
 * CollectorArchitectureTest}: controller → service → repository/integration → model, with
 * configuration wiring everything and security/logging/api as narrow side layers.
 *
 * <p>Top-level packages under {@code com.kholodilin.repogrowth} are functional areas (catalog,
 * traffic, collection, …), not layers — layer membership is defined by the nested package names
 * shared across those areas. Violations are fixed in code; there are no ignored dependencies,
 * frozen rules or excludes.
 */
@AnalyzeClasses(
    packages = "com.kholodilin.repogrowth",
    importOptions = ImportOption.DoNotIncludeTests.class)
class BackendArchitectureTest {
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

  /** The root package holds only the application entry point. */
  private static final DescribedPredicate<JavaClass> APPLICATION =
      DescribedPredicate.describe(
          "the root RepoGrowthMonitorApplication",
          c ->
              c.getPackageName().equals(ROOT)
                  && c.getSimpleName().equals("RepoGrowthMonitorApplication"));

  @ArchTest
  static final ArchRule layers =
      layeredArchitecture()
          .consideringAllDependencies()
          .layer("Controller")
          .definedBy(CONTROLLER)
          .layer("Service")
          .definedBy(SERVICE)
          .layer("Repository")
          .definedBy(REPOSITORY)
          .layer("Integration")
          .definedBy(INTEGRATION)
          .layer("Model")
          .definedBy(MODEL)
          .layer("Configuration")
          .definedBy(CONFIGURATION, CONFIG)
          .layer("Security")
          .definedBy(SECURITY)
          .optionalLayer("Logging")
          .definedBy(LOGGING)
          .optionalLayer("Api")
          .definedBy(API)
          .layer("Application")
          .definedBy(APPLICATION)
          .whereLayer("Application")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Configuration")
          .mayOnlyBeAccessedByLayers("Application")
          .whereLayer("Controller")
          .mayOnlyBeAccessedByLayers("Configuration")
          .whereLayer("Service")
          .mayOnlyBeAccessedByLayers("Controller", "Configuration", "Api", "Security")
          .whereLayer("Repository")
          .mayOnlyBeAccessedByLayers("Service", "Configuration")
          .whereLayer("Integration")
          .mayOnlyBeAccessedByLayers("Service", "Configuration")
          .whereLayer("Security")
          .mayOnlyBeAccessedByLayers("Controller", "Configuration", "Api")
          .whereLayer("Model")
          .mayOnlyBeAccessedByLayers(
              "Controller",
              "Service",
              "Repository",
              "Integration",
              "Security",
              "Configuration",
              "Api",
              "Logging")
          .whereLayer("Logging")
          .mayOnlyBeAccessedByLayers("Controller", "Service", "Security", "Configuration", "Api")
          .whereLayer("Api")
          .mayOnlyBeAccessedByLayers(
              "Controller", "Service", "Security", "Configuration", "Logging", "Application");

  @ArchTest
  static final ArchRule integrationDoesNotDependOnRepository =
      noClasses()
          .that()
          .resideInAPackage(INTEGRATION)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(REPOSITORY)
          .because("checkpoint and queue ownership belong to service, not integration");

  @ArchTest
  static final ArchRule integrationDoesNotDependOnService =
      noClasses()
          .that()
          .resideInAPackage(INTEGRATION)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(SERVICE)
          .because("integration never calls back into service");

  @ArchTest
  static final ArchRule rootPackageHoldsOnlyTheApplication =
      classes()
          .that()
          .resideInAPackage(ROOT)
          .should()
          .haveSimpleName("RepoGrowthMonitorApplication")
          .because("the root package is the entry point and nothing else");

  @ArchTest
  static final ArchRule applicationOnlyImportsConfiguration =
      classes()
          .that(APPLICATION)
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage(
              "java..",
              "org.springframework..",
              CONFIGURATION,
              CONFIG,
              ROOT,
              ROOT + ".common.config..");

  @ArchTest
  static final ArchRule modelIsFrameworkFree =
      noClasses()
          .that()
          .resideInAPackage(MODEL)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..",
              "tools.jackson..",
              "com.fasterxml..",
              "jakarta..",
              "javax..",
              "java.net.http..",
              "java.sql..",
              "org.slf4j..",
              "com.github.benmanes..",
              "io.micrometer..",
              "com.kholodilin.idempotency..",
              "com.kholodilin.collector.contracts..")
          .because(
              "model holds plain states, errors and settings: no Spring, JSON, HTTP, storage or wire contracts");

  @ArchTest
  static final ArchRule serviceKnowsNeitherHttpNorSecurityNorBoundProperties =
      noClasses()
          .that()
          .resideInAPackage(SERVICE)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework.http..",
              "org.springframework.web..",
              "org.springframework.security..",
              "org.springframework.boot.context.properties..",
              "jakarta.servlet..")
          .because(
              "services decide on semantic outcomes, not on HTTP, security or bound properties");

  @ArchTest
  static final ArchRule repositoryKnowsNoWebTypes =
      noClasses()
          .that()
          .resideInAPackage(REPOSITORY)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework.http..", "org.springframework.web..", "jakarta.servlet..");

  @ArchTest
  static final ArchRule loggingOnlyUsesJdkAndSlf4j =
      classes()
          .that()
          .resideInAPackage(LOGGING)
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage(
              "java..",
              "org.slf4j..",
              "io.micrometer..",
              "jakarta.servlet..",
              "org.springframework..",
              LOGGING,
              API,
              MODEL);

  @ArchTest
  static final ArchRule configurationPropertiesLiveInConfiguration =
      classes()
          .that()
          .areAnnotatedWith(ConfigurationProperties.class)
          .or()
          .areAnnotatedWith(Configuration.class)
          .should()
          .resideInAnyPackage(CONFIGURATION, CONFIG);

  @ArchTest
  static final ArchRule controllersDoNotBypassServiceToRepository =
      noClasses()
          .that()
          .resideInAPackage(CONTROLLER)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(REPOSITORY)
          .because("controllers reach persistence only through services");

  @ArchTest
  static final ArchRule servicesDoNotDependOnControllers =
      noClasses()
          .that()
          .resideInAPackage(SERVICE)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(CONTROLLER);

  @ArchTest
  static final ArchRule repositoriesDoNotDependOnServices =
      noClasses()
          .that()
          .resideInAPackage(REPOSITORY)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(SERVICE)
          .because("repository never depends upward on service");

  @ArchTest
  static final ArchRule commonDoesNotDependOnBusinessModules =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".common..")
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
              ROOT + ".identity..");
}
