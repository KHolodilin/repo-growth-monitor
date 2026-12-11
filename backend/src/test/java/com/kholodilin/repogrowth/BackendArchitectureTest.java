package com.kholodilin.repogrowth;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.architecture.BusinessModuleSlices;
import com.kholodilin.repogrowth.architecture.CrossModuleContractCondition;
import com.kholodilin.repogrowth.architecture.CrossModuleContracts;
import com.kholodilin.repogrowth.architecture.ForeignLayerCondition;
import com.kholodilin.repogrowth.architecture.ForeignRepositoryCondition;
import com.kholodilin.repogrowth.architecture.KnownAreaLayerCondition;
import com.kholodilin.repogrowth.architecture.ModulePackages;
import com.kholodilin.repogrowth.catalog.repository.RepositoryJdbcRepository;
import com.kholodilin.repogrowth.catalog.service.CrossModuleContractViolationFixture;
import com.kholodilin.repogrowth.catalog.service.ForeignControllerViolationFixture;
import com.kholodilin.repogrowth.catalog.service.ForeignIntegrationViolationFixture;
import com.kholodilin.repogrowth.catalog.service.ModuleCycleCatalogFixture;
import com.kholodilin.repogrowth.catalog.service.OwnRepositoryAllowedFixture;
import com.kholodilin.repogrowth.catalog.weird.BadLayerFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryArrayFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryClassLiteralFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryConstructionFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryGenericSuperclassFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryListFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryNestedGenericFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryNestedSourceFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryParameterFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryReturnTypeFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositorySupertypeFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositorySupplierFixture;
import com.kholodilin.repogrowth.collection.service.ForeignRepositoryViolationFixture;
import com.kholodilin.repogrowth.search.service.CrossModuleContractAllowedFixture;
import com.kholodilin.repogrowth.search.service.ModuleCycleSearchFixture;
import com.kholodilin.repogrowth.unknownmod.service.UnknownModuleFixture;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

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
  private static final String UTIL = "..util..";

  /** The root package holds only the application entry point. */
  private static final DescribedPredicate<JavaClass> APPLICATION =
      DescribedPredicate.describe(
          "the root RepoGrowthMonitorApplication",
          c ->
              c.getPackageName().equals(ROOT)
                  && c.getSimpleName().equals("RepoGrowthMonitorApplication"));

  /**
   * Spring wiring packages ({@code ..configuration..} / {@code ..config..}), excluding {@code
   * ..model.config..} so domain config types stay in the Model layer (badges brief).
   */
  private static final DescribedPredicate<JavaClass> CONFIGURATION_LAYER =
      DescribedPredicate.describe(
          "configuration/config packages outside model",
          c -> {
            String pkg = c.getPackageName();
            if (pkg.contains(".model.")) {
              return false;
            }
            return pkg.contains(".configuration.")
                || pkg.endsWith(".configuration")
                || pkg.contains(".config.")
                || pkg.endsWith(".config");
          });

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
          .definedBy(CONFIGURATION_LAYER)
          .layer("Security")
          .definedBy(SECURITY)
          .optionalLayer("Logging")
          .definedBy(LOGGING)
          .optionalLayer("Api")
          .definedBy(API)
          .optionalLayer("Util")
          .definedBy(UTIL)
          .layer("Application")
          .definedBy(APPLICATION)
          .whereLayer("Application")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Configuration")
          .mayOnlyBeAccessedByLayers("Application", "Util")
          .whereLayer("Controller")
          .mayOnlyBeAccessedByLayers("Configuration", "Util")
          .whereLayer("Service")
          .mayOnlyBeAccessedByLayers("Controller", "Configuration", "Api", "Security", "Util")
          .whereLayer("Repository")
          .mayOnlyBeAccessedByLayers("Service", "Configuration", "Util")
          .whereLayer("Integration")
          .mayOnlyBeAccessedByLayers("Service", "Configuration")
          .whereLayer("Security")
          .mayOnlyBeAccessedByLayers("Controller", "Configuration", "Api", "Util")
          .whereLayer("Model")
          .mayOnlyBeAccessedByLayers(
              "Controller",
              "Service",
              "Repository",
              "Integration",
              "Security",
              "Configuration",
              "Api",
              "Logging",
              "Util")
          .whereLayer("Logging")
          .mayOnlyBeAccessedByLayers("Controller", "Service", "Security", "Configuration", "Api")
          .whereLayer("Api")
          .mayOnlyBeAccessedByLayers(
              "Controller",
              "Service",
              "Security",
              "Configuration",
              "Logging",
              "Application",
              "Util")
          .whereLayer("Util")
          .mayOnlyBeAccessedByLayers(
              "Controller",
              "Service",
              "Repository",
              "Integration",
              "Security",
              "Configuration",
              "Api",
              "Logging");

  @ArchTest
  static final ArchRule topLevelRecordsLiveInModel =
      classes()
          .that()
          .areTopLevelClasses()
          .and()
          .areRecords()
          .and()
          .resideOutsideOfPackages(CONFIGURATION, CONFIG, SECURITY, API)
          .should()
          .resideInAPackage(MODEL)
          .because(
              "top-level records/DTOs belong in model packages, not repository, service, or other layers");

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

  @ArchTest
  static final ArchRule domainExceptionTypesLiveInModelOrApi =
      classes()
          .that()
          .haveSimpleNameEndingWith("Exception")
          .and()
          .areTopLevelClasses()
          .should()
          .resideInAnyPackage(MODEL, API)
          .because(
              "domain *Exception types belong in model (API transport exceptions stay in api)");

  @ArchTest
  static final ArchRule nonModelPackagesHoldNoDomainExceptions =
      noClasses()
          .that()
          .resideInAnyPackage(
              CONTROLLER,
              SERVICE,
              REPOSITORY,
              INTEGRATION,
              CONFIGURATION,
              CONFIG,
              SECURITY,
              LOGGING,
              UTIL)
          .should()
          .haveSimpleNameEndingWith("Exception")
          .because("domain *Exception types must not live outside model/api");

  @ArchTest
  static final ArchRule serviceCollaboratorsArePublicServices =
      classes()
          .that()
          .haveSimpleName("BadgeOwnerMetricsFiller")
          .or()
          .haveSimpleName("BadgeOwnerMetricsSources")
          .or()
          .haveSimpleName("BadgeRepositoryMetricsFiller")
          .or()
          .haveSimpleName("PortfolioSeriesBuilder")
          .or()
          .haveSimpleName("TopRepositoriesAssembler")
          .or()
          .haveSimpleName("BadgePublicationConfigValidator")
          .or()
          .haveSimpleName("BadgeRedirectDestination")
          .or()
          .haveSimpleName("CollectionRequestCreation")
          .or()
          .haveSimpleName("CredentialEncryption")
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(org.springframework.stereotype.Service.class)
          .because("injectable service collaborators are public @Service beans");

  @ArchTest
  static final ArchRule staticHelpersLiveInUtil =
      classes()
          .that()
          .haveSimpleName("ScopedIdempotency")
          .or()
          .haveSimpleName("BadgeConfigParsing")
          .or()
          .haveSimpleName("ProfileBadgeConfigBuilder")
          .or()
          .haveSimpleName("RepositoryBadgeConfigBuilder")
          .or()
          .haveSimpleName("PortfolioGrowthConfigBuilder")
          .or()
          .haveSimpleName("TopRepositoriesConfigBuilder")
          .or()
          .haveSimpleName("ViewCounterConfigBuilder")
          .or()
          .haveSimpleName("BadgeMetricsConfigValidator")
          .or()
          .haveSimpleName("BadgeTopConfigValidator")
          .or()
          .haveSimpleName("BadgeKpiResolver")
          .or()
          .haveSimpleName("PortfolioGrowthCompleteDays")
          .or()
          .haveSimpleName("PortfolioGrowthDeltaSeries")
          .or()
          .haveSimpleName("GitHubMarkSvg")
          .or()
          .haveSimpleName("PortfolioChartLabels")
          .or()
          .haveSimpleName("PortfolioGrowthLayout")
          .or()
          .haveSimpleName("PortfolioGrowthSummary")
          .or()
          .haveSimpleName("StatisticsCardHeader")
          .or()
          .haveSimpleName("StatisticsCardRows")
          .or()
          .haveSimpleName("SvgTextLinePacker")
          .or()
          .haveSimpleName("SvgTextTokenizer")
          .or()
          .haveSimpleName("SvgTextWrap")
          .or()
          .haveSimpleName("TopRepositoriesHtmlCards")
          .or()
          .haveSimpleName("TopRepositoriesRowRenderer")
          .or()
          .haveSimpleName("TopRepositoriesSvgGeometry")
          .or()
          .haveSimpleName("PortfolioRowMapper")
          .or()
          .haveSimpleName("PortfolioSeriesMath")
          .or()
          .haveSimpleName("PortfolioSnapshotBuilder")
          .or()
          .haveSimpleName("PortfolioStatsSeriesMath")
          .or()
          .haveSimpleName("PortfolioTrafficLeaders")
          .or()
          .haveSimpleName("PortfolioTrafficNotices")
          .or()
          .haveSimpleName("PortfolioTrafficSeriesMath")
          .or()
          .haveSimpleName("AdminCollectionJobMapping")
          .or()
          .haveSimpleName("CollectorDiscoveryApplier")
          .or()
          .haveSimpleName("CollectorResultIdentity")
          .or()
          .haveSimpleName("CollectorResultValidator")
          .or()
          .haveSimpleName("CollectorSuccessApplier")
          .or()
          .haveSimpleName("GitHubBudgetAcquisition")
          .or()
          .haveSimpleName("GrowthEventCommunityDetections")
          .or()
          .haveSimpleName("GrowthEventDetectionSupport")
          .or()
          .haveSimpleName("GrowthEventMilestoneDetections")
          .or()
          .haveSimpleName("GrowthEventSocialPreview")
          .or()
          .haveSimpleName("CatalogHealthFactsApply")
          .or()
          .haveSimpleName("OwnerDirectorySort")
          .or()
          .haveSimpleName("PublicationModuleFlags")
          .or()
          .haveSimpleName("OwnerDirectoryPaging")
          .or()
          .haveSimpleName("PublicPageSuffix")
          .or()
          .haveSimpleName("OwnerDailyHistoryAggregator")
          .or()
          .haveSimpleName("PortfolioTrafficCompleteness")
          .or()
          .haveSimpleName("OwnerStatsHistoryBuilder")
          .or()
          .haveSimpleName("GitHubAccessCheckMapping")
          .or()
          .haveSimpleName("GitHubAccessCheckSql")
          .or()
          .haveSimpleName("PublicationPolicyGuard")
          .or()
          .haveSimpleName("GitHubOAuthAuthorizeRules")
          .or()
          .haveSimpleName("GitHubOAuthAuthorizeSubmit")
          .or()
          .haveSimpleName("GitHubOAuthEmulatorPages")
          .or()
          .haveSimpleName("GitHubOAuthTokenExchange")
          .or()
          .haveSimpleName("MeResponseFactory")
          .or()
          .haveSimpleName("AuthProviderRequirements")
          .or()
          .haveSimpleName("MockCredentialAuthenticator")
          .or()
          .haveSimpleName("PeriodParser")
          .or()
          .haveSimpleName("StatsTotalsMath")
          .or()
          .haveSimpleName("SnapshotHistoryMath")
          .or()
          .haveSimpleName("TrafficCompleteness")
          .or()
          .haveSimpleName("PortfolioHighlightMath")
          .or()
          .haveSimpleName("PortfolioHighlightChooser")
          .or()
          .haveSimpleName("PortfolioGrowthAggregator")
          .or()
          .haveSimpleName("GrowthEventDetections")
          .or()
          .haveSimpleName("ReadmeSignificance")
          .or()
          .haveSimpleName("BadgeConfigCodec")
          .or()
          .haveSimpleName("SqlTime")
          .or()
          .haveSimpleName("StatisticsCardLayout")
          .or()
          .haveSimpleName("LanguageColors")
          .or()
          .haveSimpleName("BadgePeriodLabels")
          .or()
          .haveSimpleName("BadgeBrandLinks")
          .or()
          .haveSimpleName("BadgeFooterTexts")
          .or()
          .haveSimpleName("BadgeSvgDividers")
          .or()
          .haveSimpleName("BadgeSvgPrimitives")
          .or()
          .haveSimpleName("MetricIconPaths")
          .or()
          .haveSimpleName("SparklinePath")
          .or()
          .haveSimpleName("PublicIdGenerator")
          .or()
          .haveSimpleName("GitHubBudgetCooldownPolicy")
          .or()
          .haveSimpleName("CollectorDispatchExchange")
          .or()
          .haveSimpleName("BadgeConfigFactory")
          .should()
          .resideInAPackage(UTIL)
          .because("cross-cutting helpers live in util, not repository/service/controller");

  @ArchTest
  static final ArchRule repositoryAndServiceHoldNoStaticHelpers =
      noClasses()
          .that()
          .resideInAnyPackage(REPOSITORY, SERVICE, INTEGRATION, CONTROLLER)
          .should()
          .haveSimpleName("ScopedIdempotency")
          .orShould()
          .haveSimpleName("BadgeConfigParsing")
          .orShould()
          .haveSimpleName("ProfileBadgeConfigBuilder")
          .orShould()
          .haveSimpleName("RepositoryBadgeConfigBuilder")
          .orShould()
          .haveSimpleName("PortfolioGrowthConfigBuilder")
          .orShould()
          .haveSimpleName("TopRepositoriesConfigBuilder")
          .orShould()
          .haveSimpleName("ViewCounterConfigBuilder")
          .orShould()
          .haveSimpleName("BadgeMetricsConfigValidator")
          .orShould()
          .haveSimpleName("BadgeTopConfigValidator")
          .orShould()
          .haveSimpleName("BadgeKpiResolver")
          .orShould()
          .haveSimpleName("PortfolioGrowthCompleteDays")
          .orShould()
          .haveSimpleName("PortfolioGrowthDeltaSeries")
          .orShould()
          .haveSimpleName("GitHubMarkSvg")
          .orShould()
          .haveSimpleName("PortfolioChartLabels")
          .orShould()
          .haveSimpleName("PortfolioGrowthLayout")
          .orShould()
          .haveSimpleName("PortfolioGrowthSummary")
          .orShould()
          .haveSimpleName("StatisticsCardHeader")
          .orShould()
          .haveSimpleName("StatisticsCardRows")
          .orShould()
          .haveSimpleName("SvgTextLinePacker")
          .orShould()
          .haveSimpleName("SvgTextTokenizer")
          .orShould()
          .haveSimpleName("SvgTextWrap")
          .orShould()
          .haveSimpleName("TopRepositoriesHtmlCards")
          .orShould()
          .haveSimpleName("TopRepositoriesRowRenderer")
          .orShould()
          .haveSimpleName("TopRepositoriesSvgGeometry")
          .orShould()
          .haveSimpleName("PortfolioRowMapper")
          .orShould()
          .haveSimpleName("PortfolioSeriesMath")
          .orShould()
          .haveSimpleName("PortfolioSnapshotBuilder")
          .orShould()
          .haveSimpleName("PortfolioStatsSeriesMath")
          .orShould()
          .haveSimpleName("PortfolioTrafficLeaders")
          .orShould()
          .haveSimpleName("PortfolioTrafficNotices")
          .orShould()
          .haveSimpleName("PortfolioTrafficSeriesMath")
          .orShould()
          .haveSimpleName("AdminCollectionJobMapping")
          .orShould()
          .haveSimpleName("CollectorDiscoveryApplier")
          .orShould()
          .haveSimpleName("CollectorResultIdentity")
          .orShould()
          .haveSimpleName("CollectorResultValidator")
          .orShould()
          .haveSimpleName("CollectorSuccessApplier")
          .orShould()
          .haveSimpleName("GitHubBudgetAcquisition")
          .orShould()
          .haveSimpleName("GrowthEventCommunityDetections")
          .orShould()
          .haveSimpleName("GrowthEventDetectionSupport")
          .orShould()
          .haveSimpleName("GrowthEventMilestoneDetections")
          .orShould()
          .haveSimpleName("GrowthEventSocialPreview")
          .orShould()
          .haveSimpleName("CatalogHealthFactsApply")
          .orShould()
          .haveSimpleName("OwnerDirectorySort")
          .orShould()
          .haveSimpleName("PublicationModuleFlags")
          .orShould()
          .haveSimpleName("OwnerDirectoryPaging")
          .orShould()
          .haveSimpleName("PublicPageSuffix")
          .orShould()
          .haveSimpleName("OwnerDailyHistoryAggregator")
          .orShould()
          .haveSimpleName("PortfolioTrafficCompleteness")
          .orShould()
          .haveSimpleName("OwnerStatsHistoryBuilder")
          .orShould()
          .haveSimpleName("GitHubAccessCheckMapping")
          .orShould()
          .haveSimpleName("GitHubAccessCheckSql")
          .orShould()
          .haveSimpleName("PublicationPolicyGuard")
          .orShould()
          .haveSimpleName("GitHubOAuthAuthorizeRules")
          .orShould()
          .haveSimpleName("GitHubOAuthAuthorizeSubmit")
          .orShould()
          .haveSimpleName("GitHubOAuthEmulatorPages")
          .orShould()
          .haveSimpleName("GitHubOAuthTokenExchange")
          .orShould()
          .haveSimpleName("MeResponseFactory")
          .orShould()
          .haveSimpleName("AuthProviderRequirements")
          .orShould()
          .haveSimpleName("MockCredentialAuthenticator")
          .orShould()
          .haveSimpleName("PeriodParser")
          .orShould()
          .haveSimpleName("StatsTotalsMath")
          .orShould()
          .haveSimpleName("SnapshotHistoryMath")
          .orShould()
          .haveSimpleName("TrafficCompleteness")
          .orShould()
          .haveSimpleName("PortfolioHighlightMath")
          .orShould()
          .haveSimpleName("PortfolioHighlightChooser")
          .orShould()
          .haveSimpleName("PortfolioGrowthAggregator")
          .orShould()
          .haveSimpleName("GrowthEventDetections")
          .orShould()
          .haveSimpleName("ReadmeSignificance")
          .orShould()
          .haveSimpleName("BadgeConfigCodec")
          .orShould()
          .haveSimpleName("SqlTime")
          .orShould()
          .haveSimpleName("StatisticsCardLayout")
          .orShould()
          .haveSimpleName("LanguageColors")
          .orShould()
          .haveSimpleName("BadgePeriodLabels")
          .orShould()
          .haveSimpleName("BadgeBrandLinks")
          .orShould()
          .haveSimpleName("BadgeFooterTexts")
          .orShould()
          .haveSimpleName("BadgeSvgDividers")
          .orShould()
          .haveSimpleName("BadgeSvgPrimitives")
          .orShould()
          .haveSimpleName("MetricIconPaths")
          .orShould()
          .haveSimpleName("SparklinePath")
          .orShould()
          .haveSimpleName("PublicIdGenerator")
          .orShould()
          .haveSimpleName("GitHubBudgetCooldownPolicy")
          .orShould()
          .haveSimpleName("CollectorDispatchExchange")
          .orShould()
          .haveSimpleName("BadgeConfigFactory")
          .because("those helpers must live in util");

  @ArchTest
  static final ArchRule accessCheckSchedulingUnavailableLivesInModel =
      classes()
          .that()
          .haveSimpleName("AccessCheckSchedulingUnavailable")
          .should()
          .resideInAPackage(MODEL)
          .because("domain scheduling failures are model types, not service types");

  /** Portfolio growth aggregation is a util helper — never a service type. */
  @ArchTest
  static final ArchRule portfolioGrowthAggregatorLivesInUtil =
      classes()
          .that()
          .haveSimpleName("PortfolioGrowthAggregator")
          .should()
          .resideInAPackage(UTIL)
          .because("PortfolioGrowthAggregator is a pure helper, not a service type");

  /** Language color tables are util helpers — never service types. */
  @ArchTest
  static final ArchRule languageColorsLivesInUtil =
      classes()
          .that()
          .haveSimpleName("LanguageColors")
          .should()
          .resideInAPackage(UTIL)
          .because("LanguageColors is a pure helper, not a service type");

  /** JSON/config codecs are util helpers — never repository types. */
  @ArchTest
  static final ArchRule badgeConfigCodecLivesInUtil =
      classes()
          .that()
          .haveSimpleName("BadgeConfigCodec")
          .should()
          .resideInAPackage(UTIL)
          .because("BadgeConfigCodec is a JSON mapping helper, not a repository type");

  /**
   * Repository packages hold persistence collaborators ({@code @Repository}/{@code @Component}
   * stores). Helpers, codecs, and SQL/time utilities do not belong there — put them in {@code
   * util}.
   */
  @ArchTest
  static final ArchRule repositoryHoldsNoHelpersOrCodecs =
      noClasses()
          .that()
          .resideInAPackage(REPOSITORY)
          .and()
          .areTopLevelClasses()
          .and()
          .areNotAnnotatedWith(org.springframework.stereotype.Repository.class)
          .should()
          .haveSimpleNameEndingWith("Codec")
          .orShould()
          .haveSimpleNameEndingWith("Helper")
          .orShould()
          .haveSimpleNameEndingWith("Support")
          .orShould()
          .haveSimpleNameEndingWith("Util")
          .orShould()
          .haveSimpleName("SqlTime")
          .orShould()
          .haveSimpleNameEndingWith("Math")
          .because("non-@Repository helpers/codecs must not live in repository packages");

  /**
   * Service packages hold {@code @Service} use-cases. Pure helpers/codecs/math/aggregators belong
   * in {@code util}, even when historically nested under {@code service.*}.
   */
  @ArchTest
  static final ArchRule serviceHoldsNoHelpersOrCodecs =
      noClasses()
          .that()
          .resideInAPackage(SERVICE)
          .and()
          .areTopLevelClasses()
          .and()
          .areNotAnnotatedWith(org.springframework.stereotype.Service.class)
          .should()
          .haveSimpleNameEndingWith("Codec")
          .orShould()
          .haveSimpleNameEndingWith("Helper")
          .orShould()
          .haveSimpleNameEndingWith("Support")
          .orShould()
          .haveSimpleNameEndingWith("Util")
          .orShould()
          .haveSimpleNameEndingWith("Math")
          .orShould()
          .haveSimpleNameEndingWith("Aggregator")
          .orShould()
          .haveSimpleNameEndingWith("Chooser")
          .orShould()
          .haveSimpleNameEndingWith("Completeness")
          .orShould()
          .haveSimpleNameEndingWith("Colors")
          .orShould()
          .haveSimpleNameEndingWith("Layout")
          .orShould()
          .haveSimpleNameEndingWith("Generator")
          .orShould()
          .haveSimpleNameEndingWith("Policy")
          .orShould()
          .haveSimpleNameEndingWith("Exchange")
          .orShould()
          .haveSimpleNameEndingWith("Detections")
          .orShould()
          .haveSimpleNameEndingWith("Significance")
          .orShould()
          .haveSimpleName("SqlTime")
          .orShould()
          .haveSimpleNameEndingWith("Links")
          .orShould()
          .haveSimpleNameEndingWith("Texts")
          .orShould()
          .haveSimpleNameEndingWith("Dividers")
          .orShould()
          .haveSimpleNameEndingWith("Primitives")
          .orShould()
          .haveSimpleNameEndingWith("Paths")
          .orShould()
          .haveSimpleName("SparklinePath")
          .orShould()
          .haveSimpleNameEndingWith("Packer")
          .orShould()
          .haveSimpleNameEndingWith("Tokenizer")
          .orShould()
          .haveSimpleNameEndingWith("Geometry")
          .orShould()
          .haveSimpleName("SvgTextWrap")
          .orShould()
          .haveSimpleName("GitHubMarkSvg")
          .orShould()
          .haveSimpleName("TopRepositoriesRowRenderer")
          .orShould()
          .haveSimpleName("StatisticsCardHeader")
          .orShould()
          .haveSimpleName("StatisticsCardRows")
          .orShould()
          .haveSimpleName("TopRepositoriesHtmlCards")
          .orShould()
          .haveSimpleName("PortfolioChartLabels")
          .orShould()
          .haveSimpleName("PortfolioGrowthSummary")
          .orShould()
          .haveSimpleNameEndingWith("Builder")
          .orShould()
          .haveSimpleNameEndingWith("Parsing")
          .orShould()
          .haveSimpleName("BadgeConfigFactory")
          .because("non-@Service helpers/codecs must not live in service packages");

  /** Badge SVG/HTML render helpers keep the util.render subpackage. */
  @ArchTest
  static final ArchRule badgesRenderHelpersLiveInUtilRender =
      classes()
          .that()
          .haveSimpleName("BadgePeriodLabels")
          .or()
          .haveSimpleName("BadgeBrandLinks")
          .or()
          .haveSimpleName("BadgeFooterTexts")
          .or()
          .haveSimpleName("BadgeSvgDividers")
          .or()
          .haveSimpleName("BadgeSvgPrimitives")
          .or()
          .haveSimpleName("MetricIconPaths")
          .or()
          .haveSimpleName("SparklinePath")
          .or()
          .haveSimpleName("StatisticsCardLayout")
          .or()
          .haveSimpleName("StatisticsCardHeader")
          .or()
          .haveSimpleName("StatisticsCardRows")
          .or()
          .haveSimpleName("SvgTextLinePacker")
          .or()
          .haveSimpleName("SvgTextTokenizer")
          .or()
          .haveSimpleName("SvgTextWrap")
          .or()
          .haveSimpleName("TopRepositoriesHtmlCards")
          .or()
          .haveSimpleName("TopRepositoriesRowRenderer")
          .or()
          .haveSimpleName("TopRepositoriesSvgGeometry")
          .or()
          .haveSimpleName("GitHubMarkSvg")
          .or()
          .haveSimpleName("PortfolioChartLabels")
          .or()
          .haveSimpleName("PortfolioGrowthLayout")
          .or()
          .haveSimpleName("PortfolioGrowthSummary")
          .should()
          .resideInAPackage("..util.render..")
          .because("badges render helpers live under util.render, not service.render or flat util");

  /** service.render holds renderer beans — not pure layout/SVG helpers. */
  @ArchTest
  static final ArchRule badgesServiceRenderHoldsNoPureHelpers =
      noClasses()
          .that()
          .resideInAPackage("..badges.service.render..")
          .and()
          .areTopLevelClasses()
          .should()
          .haveSimpleNameEndingWith("Links")
          .orShould()
          .haveSimpleNameEndingWith("Texts")
          .orShould()
          .haveSimpleNameEndingWith("Dividers")
          .orShould()
          .haveSimpleNameEndingWith("Primitives")
          .orShould()
          .haveSimpleNameEndingWith("Paths")
          .orShould()
          .haveSimpleName("SparklinePath")
          .orShould()
          .haveSimpleNameEndingWith("Layout")
          .orShould()
          .haveSimpleNameEndingWith("Header")
          .orShould()
          .haveSimpleNameEndingWith("Rows")
          .orShould()
          .haveSimpleNameEndingWith("Packer")
          .orShould()
          .haveSimpleNameEndingWith("Tokenizer")
          .orShould()
          .haveSimpleName("SvgTextWrap")
          .orShould()
          .haveSimpleNameEndingWith("Cards")
          .orShould()
          .haveSimpleNameEndingWith("Geometry")
          .orShould()
          .haveSimpleName("GitHubMarkSvg")
          .orShould()
          .haveSimpleNameEndingWith("Labels")
          .orShould()
          .haveSimpleNameEndingWith("Summary")
          .orShould()
          .haveSimpleName("TopRepositoriesRowRenderer")
          .because("pure badges render helpers belong in util.render");

  /** Request-time badge config construction is a util @Component factory, not a @Service. */
  @ArchTest
  static final ArchRule badgeConfigFactoryIsComponentInUtil =
      classes()
          .that()
          .haveSimpleName("BadgeConfigFactory")
          .should()
          .resideInAPackage(UTIL)
          .andShould()
          .beAnnotatedWith(Component.class)
          .andShould()
          .notBeAnnotatedWith(org.springframework.stereotype.Service.class)
          .because(
              "BadgeConfigFactory is a Spring factory collaborator (@Component), not a use-case @Service");

  @ArchTest
  static final ArchRule dispatchSendResultLivesInModel =
      classes()
          .that()
          .haveSimpleName("DispatchSendResult")
          .should()
          .resideInAPackage(MODEL)
          .because("dispatch outcome carriers belong in model");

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
          .beAnnotatedWith(org.springframework.stereotype.Service.class)
          .orShould()
          .beAnnotatedWith(org.springframework.stereotype.Repository.class)
          .because("integration beans are @Component only");

  /** Top-level integration adapters are public {@code @Component} collaborators. */
  @ArchTest
  static final ArchRule integrationTopLevelClassesArePublicComponents =
      classes()
          .that()
          .resideInAPackage(INTEGRATION)
          .and()
          .areTopLevelClasses()
          .and()
          .areNotInterfaces()
          .and()
          .areNotAnnotations()
          .and()
          .doNotHaveSimpleName("package-info")
          .should()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Component.class)
          .because(
              "backend integration adapters are public @Component stereotypes;"
                  + " outbound transport interfaces in the same package are contracts, not beans");

  @ArchTest
  static final ArchRule collectorNodeClientIsPublicComponent =
      classes()
          .that()
          .haveSimpleName("CollectorNodeClient")
          .should()
          .resideInAPackage(INTEGRATION)
          .andShould()
          .bePublic()
          .andShould()
          .beAnnotatedWith(Component.class)
          .andShould()
          .notBeAnnotatedWith(org.springframework.stereotype.Service.class)
          .because(
              "CollectorNodeClient is an integration @Component, not a @Service or config @Bean");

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

  /**
   * API/response carriers moved into {@code model} may keep Jackson/Jakarta annotations or
   * collector-contracts fields (parity with collector's CollectionDraft carve-out). Nested types of
   * those records inherit the same exception via name prefix.
   */
  private static final DescribedPredicate<JavaClass> FRAMEWORK_FREE_MODEL_EXCEPTIONS =
      DescribedPredicate.describe(
          "API wire/response model exceptions",
          c -> {
            String name = c.getSimpleName();
            String full = c.getFullName();
            return name.equals("CollectionTaskSpec")
                || name.equals("TrackingRequest")
                || name.equals("DashboardResponse")
                || full.contains("DashboardResponse$");
          });

  @ArchTest
  static final ArchRule modelIsFrameworkFree =
      noClasses()
          .that()
          .resideInAPackage(MODEL)
          .and(DescribedPredicate.not(FRAMEWORK_FREE_MODEL_EXCEPTIONS))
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
                  + " (DashboardResponse/TrackingRequest/CollectionTaskSpec alone may carry wire shape)");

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
              "jakarta.annotation..",
              "jakarta.servlet..",
              "org.springframework..",
              "lombok..",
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

  /**
   * Service-layer Spring beans use {@code @Service}, not bare {@code @Component}.
   * {@code @ConditionalOnProperty} and other conditions stay on the type. ArchUnit treats
   * {@code @Service} as distinct from bare {@code @Component} here (no meta-annotation match).
   */
  @ArchTest
  static final ArchRule serviceLayerDoesNotUseBareComponent =
      noClasses()
          .that()
          .resideInAPackage(SERVICE)
          .should()
          .beAnnotatedWith(Component.class)
          .because("service-layer beans use @Service, not bare @Component");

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
              ROOT + ".identity..",
              ROOT + ".badges..");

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
              ROOT + ".identity.repository..",
              ROOT + ".badges.repository..")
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

  @ArchTest
  static final ArchRule productionClassesBelongToKnownAreaAndLayer =
      classes()
          .that()
          .resideInAPackage(ROOT + "..")
          .should(new KnownAreaLayerCondition())
          .because("every production class sits in a known module/technical area and agreed layer")
          .allowEmptyShould(false);

  /** Module-level DAG over functional business modules ({@code common} excluded). */
  @ArchTest
  static final ArchRule businessModulesAreFreeOfCycles =
      slices()
          .assignedFrom(BusinessModuleSlices.INSTANCE)
          .should()
          .beFreeOfCycles()
          .because("functional business modules form a DAG")
          .allowEmptyShould(false);

  /**
   * Cross-module service/model/security/configuration dependencies follow {@link
   * CrossModuleContracts#ALLOWED}.
   */
  @ArchTest
  static final ArchRule crossModuleDependenciesFollowContracts =
      classes()
          .that()
          .resideInAPackage(ROOT + "..")
          .should(new CrossModuleContractCondition())
          .because("cross-module dependencies are explicit, reviewed contracts")
          .allowEmptyShould(false);

  private static JavaClasses production;

  @BeforeAll
  static void importProduction() {
    production =
        new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(ROOT);
  }

  private static JavaClasses fixture(Class<?>... classes) {
    return new ClassFileImporter().importClasses(classes);
  }

  private static void assertRejects(ArchRule rule, Class<?> fixture, String expectedMessage) {
    assertThatThrownBy(() -> rule.check(fixture(fixture)))
        .as("%s must reject %s", rule.getDescription(), fixture.getSimpleName())
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(expectedMessage)
        .hasMessageContaining(fixture.getName());
  }

  /** Positive/negative effectiveness checks for the foreign-repository ArchUnit rule. */
  @Test
  void foreignRepositoryRuleAllowsOwnRepositoryAndRejectsForeign() {
    assertThatCode(() -> modulesDoNotDependOnForeignRepositories.check(production))
        .doesNotThrowAnyException();
    assertThatCode(() -> collectionServicesDoNotDependOnForeignRepositories.check(production))
        .doesNotThrowAnyException();
    assertThatCode(() ->
            modulesDoNotDependOnForeignRepositories.check(
                fixture(OwnRepositoryAllowedFixture.class, RepositoryJdbcRepository.class)))
        .doesNotThrowAnyException();

    for (Class<?> violation :
        List.of(
            ForeignRepositoryViolationFixture.class,
            ForeignRepositorySupplierFixture.class,
            ForeignRepositoryListFixture.class,
            ForeignRepositoryParameterFixture.class,
            ForeignRepositoryReturnTypeFixture.class,
            ForeignRepositoryNestedGenericFixture.class,
            ForeignRepositoryArrayFixture.class,
            ForeignRepositoryConstructionFixture.class,
            ForeignRepositoryClassLiteralFixture.class,
            ForeignRepositorySupertypeFixture.class,
            ForeignRepositoryGenericSuperclassFixture.class)) {
      assertRejects(
          modulesDoNotDependOnForeignRepositories,
          violation,
          "depends on foreign repository " + RepositoryJdbcRepository.class.getName());
    }
    assertThatThrownBy(() ->
            modulesDoNotDependOnForeignRepositories.check(
                fixture(ForeignRepositoryNestedSourceFixture.Holder.class)))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(ForeignRepositoryNestedSourceFixture.Holder.class.getName())
        .hasMessageContaining("foreign repository");

    assertThat(
            ModulePackages.functionalModule(
                production.get(ROOT + ".traffic.service.TrafficReadService")))
        .isEqualTo("traffic");
    assertThat(ModulePackages.functionalModule(production.get(ROOT + ".common.model.GrowthMath")))
        .isNull();
  }

  @Test
  void foreignLayerRulesRejectForeignControllerAndIntegration() {
    assertThatCode(() -> modulesDoNotDependOnForeignControllers.check(production))
        .doesNotThrowAnyException();
    assertThatCode(() -> modulesDoNotDependOnForeignIntegration.check(production))
        .doesNotThrowAnyException();
    JavaClasses own = fixture(OwnRepositoryAllowedFixture.class);
    assertThatCode(() -> modulesDoNotDependOnForeignControllers.check(own))
        .doesNotThrowAnyException();
    assertThatCode(() -> modulesDoNotDependOnForeignIntegration.check(own))
        .doesNotThrowAnyException();

    assertRejects(
        modulesDoNotDependOnForeignControllers,
        ForeignControllerViolationFixture.class,
        "depends on foreign controller");
    assertRejects(
        modulesDoNotDependOnForeignIntegration,
        ForeignIntegrationViolationFixture.class,
        "depends on foreign integration");
  }

  @Test
  void areaMembershipRuleRejectsUnknownModuleAndBadLayer() {
    assertThatCode(() -> productionClassesBelongToKnownAreaAndLayer.check(production))
        .doesNotThrowAnyException();
    assertThatCode(() ->
            productionClassesBelongToKnownAreaAndLayer.check(
                fixture(OwnRepositoryAllowedFixture.class)))
        .doesNotThrowAnyException();

    assertRejects(
        productionClassesBelongToKnownAreaAndLayer,
        UnknownModuleFixture.class,
        "resides in unknown area 'unknownmod'");
    assertRejects(
        productionClassesBelongToKnownAreaAndLayer,
        BadLayerFixture.class,
        "in area 'catalog' is not in an agreed layer package");
  }

  @Test
  void moduleCycleRuleRejectsCycleFixturePair() {
    assertThatCode(() ->
            businessModulesAreFreeOfCycles.check(
                fixture(
                    CrossModuleContractAllowedFixture.class, OwnRepositoryAllowedFixture.class)))
        .doesNotThrowAnyException();

    assertThatThrownBy(() ->
            businessModulesAreFreeOfCycles.check(
                fixture(ModuleCycleCatalogFixture.class, ModuleCycleSearchFixture.class)))
        .isInstanceOf(AssertionError.class)
        .hasMessageContainingAll("Cycle", "catalog", "search")
        .hasMessageContaining(ModuleCycleCatalogFixture.class.getName())
        .hasMessageContaining(ModuleCycleSearchFixture.class.getName());
  }

  @Test
  void crossModuleContractRuleAllowsListedAndRejectsUnlisted() {
    assertThatCode(() ->
            crossModuleDependenciesFollowContracts.check(
                fixture(
                    CrossModuleContractAllowedFixture.class, OwnRepositoryAllowedFixture.class)))
        .doesNotThrowAnyException();

    assertRejects(
        crossModuleDependenciesFollowContracts,
        CrossModuleContractViolationFixture.class,
        "violates cross-module contract catalog -> search: "
            + ROOT
            + ".search.service.SearchQueryService");
    assertRejects(
        crossModuleDependenciesFollowContracts,
        ModuleCycleSearchFixture.class,
        "violates cross-module contract search -> catalog");
    // Repository/controller/integration edges belong to the dedicated foreign-layer rules.
    assertThatCode(() ->
            crossModuleDependenciesFollowContracts.check(
                fixture(
                    ForeignRepositoryViolationFixture.class,
                    ForeignControllerViolationFixture.class,
                    ForeignIntegrationViolationFixture.class)))
        .doesNotThrowAnyException();
  }

  @Test
  void crossModuleContractsAreWellFormedAndAcyclic() {
    Map<String, Set<String>> edges = new TreeMap<>();
    Set<String> seen = new HashSet<>();
    for (CrossModuleContracts.Contract contract : CrossModuleContracts.ALLOWED) {
      String target = contract.targetType();
      assertThat(seen.add(contract.sourceModule() + "->" + target))
          .as("duplicate contract %s", contract)
          .isTrue();
      assertThat(ModulePackages.BUSINESS_MODULES)
          .as("contract modules %s", contract)
          .contains(contract.sourceModule(), contract.targetModule());
      assertThat(contract.sourceModule()).isNotEqualTo(contract.targetModule());
      assertThat(contract.reason()).as("reason for %s", contract).isNotBlank();
      assertThat(target).startsWith(ROOT + "." + contract.targetModule() + ".");
      assertThat(target)
          .as("foreign repository/controller/integration are never contracts: %s", contract)
          .doesNotContain(".repository", ".controller", ".integration");
      if (contract.isPackagePattern()) {
        String pkg = target.substring(0, target.length() - 2);
        assertThat(production.stream().anyMatch(c -> c.getPackageName().startsWith(pkg)))
            .as("contract package %s exists in production", pkg)
            .isTrue();
      } else {
        assertThat(production.contain(target))
            .as("contract type %s exists in production", target)
            .isTrue();
      }
      edges
          .computeIfAbsent(contract.sourceModule(), k -> new TreeSet<>())
          .add(contract.targetModule());
    }
    assertThat(edges.get("catalog")).as("catalog depends on no business module").isNull();
    Set<String> dependOnCollection =
        edges.entrySet().stream()
            .filter(e -> e.getValue().contains("collection"))
            .map(Map.Entry::getKey)
            .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
    assertThat(dependOnCollection)
        .as("only portfolio may depend on collection (progress overlay)")
        .isSubsetOf("portfolio");
    assertThat(findCycle(edges)).as("allowlisted module graph is a DAG").isEmpty();
  }

  private static List<String> findCycle(Map<String, Set<String>> edges) {
    Map<String, Integer> state = new HashMap<>();
    Deque<String> path = new ArrayDeque<>();
    for (String start : edges.keySet()) {
      List<String> cycle = visit(start, edges, state, path);
      if (!cycle.isEmpty()) {
        return cycle;
      }
    }
    return List.of();
  }

  private static List<String> visit(
      String node, Map<String, Set<String>> edges, Map<String, Integer> state, Deque<String> path) {
    Integer current = state.get(node);
    if (current != null && current == 2) {
      return List.of();
    }
    if (current != null && current == 1) {
      List<String> cycle = new ArrayList<>(path);
      cycle.add(node);
      return cycle;
    }
    state.put(node, 1);
    path.addLast(node);
    for (String next : edges.getOrDefault(node, Set.of())) {
      List<String> cycle = visit(next, edges, state, path);
      if (!cycle.isEmpty()) {
        return cycle;
      }
    }
    path.removeLast();
    state.put(node, 2);
    return List.of();
  }
}
