package com.kholodilin.repogrowth;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.architecture.ForeignLayerCondition;
import com.kholodilin.repogrowth.architecture.ForeignRepositoryCondition;
import com.kholodilin.repogrowth.architecture.ModulePackages;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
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

  /**
   * Product backend must not re-parse GitHub wire JSON. Collector fills typed collector-contracts;
   * deleted GitHub*Response / GitHubSnapshotMapper types must stay gone.
   */
  @ArchTest
  static final ArchRule productDoesNotShipGitHubWireDtos =
      noClasses()
          .that()
          .resideInAPackage(ROOT + "..")
          .should()
          .haveSimpleNameEndingWith("GitHubRepositoryResponse")
          .orShould()
          .haveSimpleNameEndingWith("GitHubSearchItem")
          .orShould()
          .haveSimpleName("GitHubSnapshotMapper")
          .because("GitHub wire mapping belongs in github-collector only")
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule collectionServicesDoNotDependOnJacksonJsonNode =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".collection.service..")
          .should()
          .dependOnClassesThat(
              DescribedPredicate.describe(
                  "Jackson JsonNode types",
                  c ->
                      c.getName().equals("tools.jackson.databind.JsonNode")
                          || c.getName().startsWith("tools.jackson.databind.node.")
                          || c.getName().equals("com.fasterxml.jackson.databind.JsonNode")
                          || c.getName().startsWith("com.fasterxml.jackson.databind.node.")))
          .because("collection services apply typed collector-contracts, not GitHub JsonNode trees")
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule topicsServicesDoNotDependOnSearchRepositories =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".topics.service..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage(ROOT + ".search.repository..")
          .because("topics must not reach into search persistence")
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule topicsServicesDoNotDependOnSearchCompetitorCardService =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".topics.service..")
          .should()
          .dependOnClassesThat()
          .haveFullyQualifiedName(ROOT + ".search.service.CompetitorCardService")
          .because(
              "topics competitor cards use catalog assembler, not search CompetitorCardService")
          .allowEmptyShould(false);

  /**
   * Collection orchestration may call subject-module services, never foreign JDBC repositories.
   * Planning remains in collection; persistence of domain rows stays with catalog/search/topics/…
   */
  @ArchTest
  static final ArchRule collectionServicesDoNotDependOnForeignRepositories =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".collection.service..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              ROOT + ".catalog.repository..",
              ROOT + ".search.repository..",
              ROOT + ".topics.repository..",
              ROOT + ".events.repository..",
              ROOT + ".stats.repository..",
              ROOT + ".traffic.repository..",
              ROOT + ".administration.repository..",
              ROOT + ".credentials.repository..",
              ROOT + ".identity.repository..")
          .because("collection services orchestrate via subject-module services only")
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule modulesDoNotDependOnForeignRepositories =
      classes()
          .that()
          .resideInAPackage(ROOT + "..")
          .and()
          .resideOutsideOfPackage(ROOT + ".common..")
          .should(new ForeignRepositoryCondition())
          .because("a functional module may use only its own repositories")
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule modulesDoNotDependOnForeignControllers =
      classes()
          .that()
          .resideInAPackage(ROOT + "..")
          .and()
          .resideOutsideOfPackage(ROOT + ".common..")
          .should(
              new ForeignLayerCondition(
                  "controller", "a functional module must not use foreign controllers"))
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule modulesDoNotDependOnForeignIntegration =
      classes()
          .that()
          .resideInAPackage(ROOT + "..")
          .and()
          .resideOutsideOfPackage(ROOT + ".common..")
          .should(
              new ForeignLayerCondition(
                  "integration", "a functional module must not use foreign integration adapters"))
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule backendDoesNotDependOnCollectorImplementation =
      noClasses()
          .that()
          .resideInAPackage(ROOT + "..")
          .should()
          .dependOnClassesThat(
              DescribedPredicate.describe(
                  "collector implementation (not contracts)",
                  c ->
                      c.getPackageName().startsWith("com.kholodilin.collector")
                          && !c.getPackageName().startsWith("com.kholodilin.collector.contracts")))
          .because("backend depends on collector-contracts only, never github-collector")
          .allowEmptyShould(false);

  /** Positive/negative effectiveness checks for the foreign-repository ArchUnit rule. */
  @Test
  void foreignRepositoryRuleAllowsOwnRepositoryAndRejectsForeign() {
    JavaClasses production =
        new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(ROOT);
    assertThatCode(() -> modulesDoNotDependOnForeignRepositories.check(production))
        .doesNotThrowAnyException();
    assertThatCode(() -> collectionServicesDoNotDependOnForeignRepositories.check(production))
        .doesNotThrowAnyException();

    JavaClasses violating =
        new ClassFileImporter()
            .importClasses(
                com.kholodilin.repogrowth.collection.service.ForeignRepositoryViolationFixture
                    .class,
                com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository.class);
    assertThatThrownBy(() -> modulesDoNotDependOnForeignRepositories.check(violating))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("foreign repository");

    assertThat(
            ModulePackages.functionalModule(
                production.get(ROOT + ".traffic.service.TrafficReadService")))
        .isEqualTo("traffic");
    assertThat(ModulePackages.functionalModule(production.get(ROOT + ".common.model.GrowthMath")))
        .isNull();
  }
}
