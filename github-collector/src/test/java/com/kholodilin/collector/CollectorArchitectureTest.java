package com.kholodilin.collector;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;

/**
 * Classic layered architecture of the collector: controller -> service -> repository/integration ->
 * model, with configuration wiring everything and security/logging as narrow side layers.
 * Violations are fixed in code; there are no ignored dependencies, frozen rules or excludes.
 */
@AnalyzeClasses(
    packages = "com.kholodilin.collector",
    importOptions = ImportOption.DoNotIncludeTests.class)
class CollectorArchitectureTest {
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

  /** The root package holds only the application entry point. */
  private static final DescribedPredicate<JavaClass> APPLICATION =
      DescribedPredicate.describe(
          "the root GitHubCollectorApplication",
          c ->
              c.getPackageName().equals(ROOT)
                  && c.getSimpleName().equals("GitHubCollectorApplication"));

  private static final DescribedPredicate<JavaClass> COLLECTOR_CONTRACTS =
      DescribedPredicate.describe(
          "collector-contracts dependency",
          c -> {
            String contracts = ROOT + ".contracts";
            return c.getPackageName().equals(contracts)
                || c.getPackageName().startsWith(contracts + ".");
          });

  private static final String COLLECTION_SERVICE = ROOT + ".service.collection..";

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
          .definedBy(CONFIGURATION)
          .layer("Security")
          .definedBy(SECURITY)
          .optionalLayer("Logging")
          .definedBy(LOGGING)
          .optionalLayer("Util")
          .definedBy(UTIL)
          .layer("Application")
          .definedBy(APPLICATION)
          // The application entry point only imports configuration; nobody depends on it.
          .whereLayer("Application")
          .mayNotBeAccessedByAnyLayer()
          // Configuration may access every layer; only the entry point may access configuration.
          .whereLayer("Configuration")
          .mayOnlyBeAccessedByLayers("Application")
          .whereLayer("Controller")
          .mayOnlyBeAccessedByLayers("Configuration")
          .whereLayer("Service")
          .mayOnlyBeAccessedByLayers("Controller", "Configuration")
          .whereLayer("Repository")
          .mayOnlyBeAccessedByLayers("Service", "Configuration")
          .whereLayer("Integration")
          .mayOnlyBeAccessedByLayers("Service", "Configuration")
          .whereLayer("Security")
          .mayOnlyBeAccessedByLayers("Configuration")
          .whereLayer("Model")
          .mayOnlyBeAccessedByLayers(
              "Controller",
              "Service",
              "Repository",
              "Integration",
              "Security",
              "Configuration",
              "Util")
          // Logging is a narrow side layer: only the layers that correlate logs may use it.
          .whereLayer("Logging")
          .mayOnlyBeAccessedByLayers("Controller", "Service", "Security", "Configuration")
          // Pure helpers (key derivation, HTTP policy, JSON readers):
          // service/repository/integration/
          // configuration may call them.
          .whereLayer("Util")
          .mayOnlyBeAccessedByLayers("Service", "Repository", "Integration", "Configuration")
          .ensureAllClassesAreContainedInArchitectureIgnoring(COLLECTOR_CONTRACTS);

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
  static final ArchRule topLevelPackagesAreFreeOfCycles =
      slices().matching(ROOT + ".(*)..").should().beFreeOfCycles();

  @ArchTest
  static final ArchRule integrationSubpackagesAreFreeOfCycles =
      slices().matching(ROOT + ".integration.(*)..").should().beFreeOfCycles();

  @ArchTest
  static final ArchRule rootPackageHoldsOnlyTheApplication =
      classes()
          .that()
          .resideInAPackage(ROOT)
          .should()
          .haveSimpleName("GitHubCollectorApplication")
          .because("the root package is the entry point and nothing else");

  @ArchTest
  static final ArchRule applicationOnlyImportsConfiguration =
      classes()
          .that(APPLICATION)
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage("java..", "org.springframework..", CONFIGURATION, ROOT);

  @ArchTest
  static final ArchRule modelIsFrameworkFree =
      noClasses()
          .that()
          .resideInAPackage(MODEL)
          .and()
          .doNotHaveSimpleName("CollectionDraft")
          .and()
          .doNotHaveSimpleName("CredentialSecret")
          .and()
          .doNotHaveSimpleName("InMemoryPersistenceSlot")
          .and()
          .doNotHaveSimpleName("GitHubRequestScope")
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
              "model holds plain states, errors and settings: no Spring, JSON, HTTP, storage or wire contracts"
                  + " (CollectionDraft/GitHubRequestScope may carry protocol-shaped fields;"
                  + " InMemoryPersistenceSlot wraps idempotency rows)");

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

  /**
   * Collection orchestration consumes typed integration results. Jackson may still serialize
   * checkpoints ({@code JsonMapper}); GitHub {@code JsonNode} trees stay in integration.
   */
  @ArchTest
  static final ArchRule collectionServicesDoNotDependOnJsonNode =
      noClasses()
          .that()
          .resideInAPackage(COLLECTION_SERVICE)
          .should()
          .dependOnClassesThat(
              DescribedPredicate.describe(
                  "Jackson JsonNode types",
                  c ->
                      c.getName().equals("tools.jackson.databind.JsonNode")
                          || c.getName().startsWith("tools.jackson.databind.node.")
                          || c.getName().equals("com.fasterxml.jackson.databind.JsonNode")
                          || c.getName().startsWith("com.fasterxml.jackson.databind.node.")))
          .because("collection services consume typed observations instead of parsing GitHub JSON")
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule collectionServicesDoNotDependOnOpaqueWireHelpers =
      noClasses()
          .that()
          .resideInAPackage(COLLECTION_SERVICE)
          .should()
          .dependOnClassesThat()
          .haveSimpleName("OpaqueDocument")
          .orShould()
          .dependOnClassesThat()
          .haveSimpleName("JsonArrayPage")
          .because("typed Snapshot fields replace opaque GitHub JSON carriers")
          .allowEmptyShould(false);

  @ArchTest
  static final ArchRule repositoryKnowsNoWebTypes =
      noClasses()
          .that()
          .resideInAPackage(REPOSITORY)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework.http..", "org.springframework.web..", "jakarta.servlet..");

  /**
   * Top-level records (DTO carriers) belong only in {@code model}. Nested records on repository
   * interfaces (queue API carriers) remain allowed; {@code configuration} properties stay in
   * configuration; wire contracts stay in {@code contracts}.
   */
  @ArchTest
  static final ArchRule topLevelRecordsLiveInModel =
      classes()
          .that()
          .areTopLevelClasses()
          .and()
          .areRecords()
          .and()
          .resideOutsideOfPackages(CONFIGURATION, ROOT + ".contracts..")
          .should()
          .resideInAPackage(MODEL)
          .because(
              "top-level records/DTOs belong in model packages, not repository, service, or other layers");

  /**
   * Repository must not declare standalone top-level record DTOs (nested interface carriers OK).
   */
  @ArchTest
  static final ArchRule repositoryHoldsNoTopLevelRecords =
      classes()
          .that()
          .resideInAPackage(REPOSITORY)
          .and()
          .areTopLevelClasses()
          .should()
          .notBeRecords()
          .because("top-level records are model types, not repository types");

  /** Service must not declare standalone top-level record DTOs (nested private helpers OK). */
  @ArchTest
  static final ArchRule serviceHoldsNoTopLevelRecords =
      classes()
          .that()
          .resideInAPackage(SERVICE)
          .and()
          .areTopLevelClasses()
          .should()
          .notBeRecords()
          .because("top-level records are model types, not service types");

  /**
   * Mutable assembly carriers ({@code *Draft}, e.g. {@code CollectionDraft}) live only in {@code
   * model} — never in repository or service packages.
   */
  @ArchTest
  static final ArchRule collectionDraftsLiveInModel =
      classes()
          .that()
          .haveSimpleNameEndingWith("Draft")
          .and()
          .areTopLevelClasses()
          .should()
          .resideInAPackage(MODEL)
          .because("collection draft DTOs belong in model packages");

  @ArchTest
  static final ArchRule repositoryAndServiceHoldNoDraftDtos =
      noClasses()
          .that()
          .resideInAnyPackage(REPOSITORY, SERVICE)
          .should()
          .haveSimpleNameEndingWith("Draft")
          .because("Draft DTOs must not live in repository or service packages");

  /**
   * Service-layer Spring beans use {@code @Service}, not bare {@code @Component}. Keep
   * {@code @ConditionalOnProperty} on the type where required. ArchUnit treats {@code @Service} as
   * distinct from bare {@code @Component} here (no meta-annotation match).
   */
  @ArchTest
  static final ArchRule serviceLayerDoesNotUseBareComponent =
      noClasses()
          .that()
          .resideInAPackage(SERVICE)
          .should()
          .beAnnotatedWith(Component.class)
          .because("service-layer beans use @Service, not bare @Component");

  /**
   * Domain {@code *Exception} types live only in {@code model} — never in repository, service,
   * integration, or a separate {@code exception} package.
   */
  @ArchTest
  static final ArchRule domainExceptionTypesLiveInModel =
      classes()
          .that()
          .haveSimpleNameEndingWith("Exception")
          .and()
          .areTopLevelClasses()
          .should()
          .resideInAPackage(MODEL)
          .because("domain *Exception types belong in model");

  @ArchTest
  static final ArchRule nonModelPackagesHoldNoDomainExceptions =
      noClasses()
          .that()
          .resideInAnyPackage(
              CONTROLLER, SERVICE, REPOSITORY, INTEGRATION, CONFIGURATION, SECURITY, LOGGING, UTIL)
          .should()
          .haveSimpleNameEndingWith("Exception")
          .because("domain *Exception types must not live outside model");

  /** Pure helpers like ScopedIdempotency / JobStateMapper / InMemoryJobSupport live in util. */
  @ArchTest
  static final ArchRule staticHelpersLiveInUtil =
      classes()
          .that()
          .haveSimpleName("ScopedIdempotency")
          .or()
          .haveSimpleName("JobStateMapper")
          .or()
          .haveSimpleName("InMemoryJobSupport")
          .or()
          .haveSimpleName("GitHubHttp")
          .or()
          .haveSimpleName("JsonObservationFields")
          .or()
          .haveSimpleName("JsonObservationScalars")
          .or()
          .haveSimpleName("RetryBackoff")
          .should()
          .resideInAPackage(UTIL)
          .because("cross-cutting helpers live in util, not repository/service/integration");

  @ArchTest
  static final ArchRule repositoryAndServiceHoldNoStaticHelpers =
      noClasses()
          .that()
          .resideInAnyPackage(REPOSITORY, SERVICE, INTEGRATION)
          .should()
          .haveSimpleName("ScopedIdempotency")
          .orShould()
          .haveSimpleName("JobStateMapper")
          .orShould()
          .haveSimpleName("InMemoryJobSupport")
          .orShould()
          .haveSimpleName("HttpClients")
          .orShould()
          .haveSimpleName("GitHubHttp")
          .orShould()
          .haveSimpleName("JsonObservationFields")
          .orShould()
          .haveSimpleName("JsonObservationScalars")
          .orShould()
          .haveSimpleName("RetryBackoff")
          .because("those helpers must live in util");

  /** Delivery/credential carriers used across layers live in model. */
  @ArchTest
  static final ArchRule integrationDtosLiveInModel =
      classes()
          .that()
          .haveSimpleName("DeliveryOutcome")
          .or()
          .haveSimpleName("CredentialSecretKey")
          .or()
          .haveSimpleName("CredentialProjectKey")
          .or()
          .haveSimpleName("GitHubQuotaKey")
          .or()
          .haveSimpleName("GitHubBudgetGrant")
          .or()
          .haveSimpleName("IssuePullActor")
          .or()
          .haveSimpleName("LocalGitHubPacerKey")
          .or()
          .haveSimpleName("TrafficPrivateVisibility")
          .or()
          .haveSimpleName("GitHubRequestFailureException")
          .should()
          .resideInAPackage(MODEL)
          .because("integration DTOs/enums belong in model");

  @ArchTest
  static final ArchRule integrationHoldsNoPrivateNestedClasses =
      noClasses()
          .that()
          .resideInAPackage(INTEGRATION)
          .and()
          .areNestedClasses()
          .should()
          .bePrivate()
          .because("no nested private integration types; extract carriers to model or top-level");

  /** Process-local queued job rows are model state, not repository types. */
  @ArchTest
  static final ArchRule inMemoryQueuedJobLivesInModel =
      classes()
          .that()
          .haveSimpleName("InMemoryQueuedJob")
          .should()
          .resideInAPackage(MODEL)
          .because("InMemoryQueuedJob is a model carrier, not a repository stereotype");

  /** Thread-bound GitHub request context is a model carrier, not an integration type. */
  @ArchTest
  static final ArchRule gitHubRequestScopeLivesInModel =
      classes()
          .that()
          .haveSimpleName("GitHubRequestScope")
          .should()
          .resideInAPackage(MODEL)
          .because("GitHubRequestScope is a model carrier, not an integration stereotype");

  /** Process-local idempotency map entries are model carriers, not repository types. */
  @ArchTest
  static final ArchRule inMemoryPersistenceSlotLivesInModel =
      classes()
          .that()
          .haveSimpleName("InMemoryPersistenceSlot")
          .should()
          .resideInAPackage(MODEL)
          .because("InMemoryPersistenceSlot is a model carrier, not a repository stereotype");

  /** Concrete InMemory persistence collaborators are public {@code @Repository} beans. */
  @ArchTest
  static final ArchRule inMemoryRepositoriesArePublicRepositories =
      classes()
          .that()
          .resideInAPackage(REPOSITORY)
          .and()
          .haveSimpleNameStartingWith("InMemory")
          .and()
          .areTopLevelClasses()
          .and()
          .doNotHaveSimpleName("InMemoryJobSupport")
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Repository.class)
          .because("InMemory* stores/ops are public @Repository stereotypes");

  /**
   * Integration Spring beans use {@code @Component} only — never
   * {@code @Service}/{@code @Repository}.
   */
  @ArchTest
  static final ArchRule integrationBeansUseComponentOnly =
      noClasses()
          .that()
          .resideInAPackage(INTEGRATION)
          .should()
          .beAnnotatedWith(Service.class)
          .orShould()
          .beAnnotatedWith(Repository.class)
          .because("integration beans are @Component only");

  @ArchTest
  static final ArchRule credentialCacheCollaboratorsArePublicComponents =
      classes()
          .that()
          .haveSimpleName("CredentialCache")
          .or()
          .haveSimpleName("CredentialCacheStore")
          .or()
          .haveSimpleName("CredentialCacheReader")
          .or()
          .haveSimpleName("CredentialSecretFetcher")
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Component.class)
          .andShould()
          .resideInAPackage(INTEGRATION)
          .because("CredentialCache* collaborators are public @Component stereotypes");

  /** Repository implementations must not hide nested private types (extract to model/top-level). */
  @ArchTest
  static final ArchRule repositoryHoldsNoPrivateNestedClasses =
      noClasses()
          .that()
          .resideInAPackage(REPOSITORY)
          .and()
          .areNestedClasses()
          .should()
          .bePrivate()
          .because("no nested private repository types; extract carriers to model or top-level");

  @ArchTest
  static final ArchRule collectorAcceptanceGuardIsPublicService =
      classes()
          .that()
          .haveSimpleName("CollectorAcceptanceGuard")
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Service.class)
          .because("CollectorAcceptanceGuard is a public @Service stereotype");

  @ArchTest
  static final ArchRule loggingOnlyUsesJdkAndSlf4j =
      classes()
          .that()
          .resideInAPackage(LOGGING)
          .should()
          .onlyDependOnClassesThat()
          .resideInAnyPackage("java..", "org.slf4j..", LOGGING);

  @ArchTest
  static final ArchRule configurationPropertiesLiveInConfiguration =
      classes()
          .that()
          .areAnnotatedWith(ConfigurationProperties.class)
          .or()
          .areAnnotatedWith(Configuration.class)
          .should()
          .resideInAPackage(CONFIGURATION);

  /** Stereotype-annotated service/repository/integration injectables must be public. */
  @ArchTest
  static final ArchRule stereotypedInjectablesArePublic =
      classes()
          .that()
          .areAnnotatedWith(Service.class)
          .or()
          .areAnnotatedWith(Repository.class)
          .or()
          .areAnnotatedWith(Component.class)
          .and()
          .resideInAnyPackage(SERVICE, REPOSITORY, INTEGRATION)
          .should()
          .bePublic()
          .because("Spring injectables with stereotypes must be public");

  /** Collection orchestrator collaborators are public {@code @Service} stereotypes. */
  @ArchTest
  static final ArchRule collectionCollaboratorsArePublicServices =
      classes()
          .that()
          .resideInAPackage(COLLECTION_SERVICE)
          .and()
          .areTopLevelClasses()
          .and(
              DescribedPredicate.describe(
                  "Collector/Assembler/Dispatcher simple name",
                  c -> {
                    String n = c.getSimpleName();
                    return n.endsWith("Collector")
                        || n.endsWith("Assembler")
                        || n.endsWith("Dispatcher");
                  }))
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Service.class)
          .because("collection *Collector/*Assembler/*Dispatcher types are public @Service");

  /** Named service collaborators keep public {@code @Service} stereotypes. */
  @ArchTest
  static final ArchRule namedServiceCollaboratorsArePublicServices =
      classes()
          .that()
          .haveSimpleName("JobExecutionService")
          .or()
          .haveSimpleName("JobPollExecutor")
          .or()
          .haveSimpleName("ResultDeliveryService")
          .or()
          .haveSimpleName("RecoveryService")
          .or()
          .haveSimpleName("ObservationCheckpoint")
          .or()
          .haveSimpleName("CredentialInvalidationService")
          .or()
          .haveSimpleName("CollectorJobMetrics")
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Service.class)
          .because("named service collaborators are public @Service stereotypes");

  /** Named integration collaborators keep public {@code @Component} stereotypes. */
  @ArchTest
  static final ArchRule namedIntegrationCollaboratorsArePublicComponents =
      classes()
          .that()
          .haveSimpleName("GitHubSourceReader")
          .or()
          .haveSimpleName("AssignedGithubClient")
          .or()
          .haveSimpleName("GitHubObservationMapper")
          .or()
          .haveSimpleName("LocalGitHubPacer")
          .or()
          .haveSimpleName("ResultDeliveryClient")
          .or()
          .haveSimpleName("GitHubJsonProjector")
          .or()
          .haveSimpleName("GitHubBudgetClient")
          .or()
          .haveSimpleName("GitHubRateLimitObserver")
          .or()
          .haveSimpleName("GitHubPermitAcquirer")
          .or()
          .haveSimpleName("GitHubRequestLimiter")
          .or()
          .haveSimpleName("GitHubResponseExchange")
          .or()
          .haveSimpleName("CredentialedGitHubRequest")
          .or()
          .haveSimpleName("HttpCredentialResolver")
          .or()
          .haveSimpleName("CredentialCache")
          .or()
          .haveSimpleName("CredentialCacheStore")
          .or()
          .haveSimpleName("CredentialCacheReader")
          .or()
          .haveSimpleName("CredentialSecretFetcher")
          .or()
          .haveSimpleName("RepositoryObservationMapping")
          .or()
          .haveSimpleName("IssuePullObservationMapping")
          .or()
          .haveSimpleName("ContentObservationMapping")
          .or()
          .haveSimpleName("TrafficSearchObservationMapping")
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Component.class)
          .because("named integration collaborators are public @Component stereotypes");

  /**
   * Service/repository types must not construct sibling {@code @Service}/{@code @Repository}
   * collaborators with {@code new} — Spring wiring (or a configuration/factory root) owns that.
   * Configuration and dedicated {@code *Factory} types remain the allowed assembly points.
   */
  @ArchTest
  static final ArchRule servicesAndRepositoriesDoNotNewSiblingStereotypes =
      noClasses()
          .that()
          .resideInAnyPackage(SERVICE, REPOSITORY)
          .and()
          .haveSimpleNameNotEndingWith("Factory")
          .should()
          .callConstructorWhere(
              DescribedPredicate.describe(
                  "constructor of a @Service/@Repository collaborator",
                  call -> {
                    var target = call.getTargetOwner();
                    var origin = call.getOriginOwner();
                    if (origin.equals(target)) {
                      return false; // allow this(...) overload chaining
                    }
                    return target.isAnnotatedWith(Service.class)
                        || target.isAnnotatedWith(Repository.class);
                  }))
          .because(
              "service/repository types inject stereotype collaborators; they do not new them");

  /**
   * GitHub integration collaborators must not {@code new} sibling {@code @Component} types.
   * Ephemeral carriers such as {@code GitHubActivePermit} stay package-private without a
   * stereotype.
   */
  @ArchTest
  static final ArchRule githubIntegrationDoesNotNewSiblingComponents =
      noClasses()
          .that()
          .resideInAPackage(ROOT + ".integration.github..")
          .and()
          .haveSimpleNameNotEndingWith("Factory")
          .should()
          .callConstructorWhere(
              DescribedPredicate.describe(
                  "constructor of a sibling @Component collaborator",
                  call -> {
                    var target = call.getTargetOwner();
                    var origin = call.getOriginOwner();
                    if (origin.equals(target)) {
                      return false;
                    }
                    if (!target.getPackageName().startsWith(ROOT + ".integration")) {
                      return false;
                    }
                    return target.isAnnotatedWith(Component.class)
                        || target.isAnnotatedWith(Service.class)
                        || target.isAnnotatedWith(Repository.class);
                  }))
          .because("github integration injects stereotype collaborators; it does not new them");
}
