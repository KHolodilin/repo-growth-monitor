package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.render.LanguageShareItem;
import com.kholodilin.repogrowth.badges.model.render.LanguagesBadgeStatus;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesData;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesModel;
import com.kholodilin.repogrowth.badges.service.BadgePublicationDependencyResolver.Module;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeOwnerMetricsFiller;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeRepositoryMetricsFiller;
import com.kholodilin.repogrowth.badges.service.metrics.MostUsedLanguagesAssembler;
import com.kholodilin.repogrowth.badges.service.metrics.PortfolioSeriesBuilder;
import com.kholodilin.repogrowth.badges.service.metrics.TopRepositoriesAssembler;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MostUsedLanguagesBadgeWiringTest {
  private static final Instant OBSERVED = Instant.parse("2026-12-09T08:00:00Z");

  private RepositoryService repositories;
  private PublicationService publication;
  private BadgePublicationDependencyResolver resolver;

  @BeforeEach
  void setUp() {
    repositories = mock(RepositoryService.class);
    publication = mock(PublicationService.class);
    resolver = new BadgePublicationDependencyResolver(repositories);
    when(repositories.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "octo", OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH));
  }

  @Test
  void sourceGroupRequiresDashboardAndStatsTogetherWithoutTraffic() {
    assertThat(resolver.sourceGroups(MostUsedLanguagesConfig.defaults()))
        .containsExactly(Set.of(Module.DASHBOARD, Module.STATS));
  }

  @Test
  void includesEveryTrackedOwnerRepositoryIncludingForksAndArchived() {
    MostUsedLanguagesConfig config = MostUsedLanguagesConfig.defaults();
    Repository fork = repo(1, true, false, true);
    Repository archived = repo(2, false, true, true);
    Repository untracked = repo(3, false, false, false);
    Repository otherOwner = repoOf(4, 2L, true);
    when(repositories.list(false)).thenReturn(List.of(fork, archived, untracked, otherOwner));

    assertThat(resolver.candidates(BadgeType.MOST_USED_LANGUAGES, config, 1L, null))
        .containsExactly(fork, archived);
    assertThat(
            resolver.includes(
                BadgeType.MOST_USED_LANGUAGES, TopRepositoriesConfig.defaults(), null, fork))
        .isFalse();
  }

  @Test
  void affectedModulesReportWhichPublishedSourceWasRevoked() {
    Repository repo = repo(1, false, false, true);
    assertThat(
            resolver.affectedModules(
                BadgeType.MOST_USED_LANGUAGES,
                MostUsedLanguagesConfig.defaults(),
                null,
                repo,
                module -> true,
                module -> module != Module.STATS))
        .containsExactly(Module.STATS);
  }

  @Test
  void publicFilterRequiresDashboardAndStatsPublication() {
    BadgePublicFilter filter = new BadgePublicFilter(publication);
    Repository both = repo(1, false, false, true);
    Repository dashboardOnly = repo(2, false, false, true);
    Repository statsOnly = repo(3, false, false, true);
    when(publication.allows(1L, PublicationService.Module.DASHBOARD)).thenReturn(true);
    when(publication.allows(1L, PublicationService.Module.STATS)).thenReturn(true);
    when(publication.allows(2L, PublicationService.Module.DASHBOARD)).thenReturn(true);
    when(publication.allows(3L, PublicationService.Module.STATS)).thenReturn(true);

    assertThat(filter.filterDashboardAndStats(List.of(both, dashboardOnly, statsOnly)))
        .containsExactly(both);
  }

  @Test
  void validatorRejectsLegacyCountsAndAcceptsPublishedSource() {
    BadgeConfigValidator validator =
        new BadgeConfigValidator(
            repositories, new BadgePublicationConfigValidator(publication, resolver));
    Repository repo = repo(1, false, false, true);
    when(repositories.list(false)).thenReturn(List.of(repo));
    when(publication.allows(1L, PublicationService.Module.DASHBOARD)).thenReturn(true);
    when(publication.allows(1L, PublicationService.Module.STATS)).thenReturn(true);

    validator.validate(
        BadgeType.MOST_USED_LANGUAGES, new MostUsedLanguagesConfig(5, true), 1L, null, Period.D30);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.MOST_USED_LANGUAGES,
                new MostUsedLanguagesConfig(4, true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.MOST_USED_LANGUAGES,
                MostUsedLanguagesConfig.defaults(),
                1L,
                1L,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.TOP_REPOSITORIES,
                MostUsedLanguagesConfig.defaults(),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void validatorRequiresSomePublishedSource() {
    BadgeConfigValidator validator =
        new BadgeConfigValidator(
            repositories, new BadgePublicationConfigValidator(publication, resolver));
    when(repositories.list(false)).thenReturn(List.of(repo(1, false, false, true)));
    when(publication.allows(1L, PublicationService.Module.DASHBOARD)).thenReturn(true);
    when(publication.allows(1L, PublicationService.Module.STATS)).thenReturn(false);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.MOST_USED_LANGUAGES,
                MostUsedLanguagesConfig.defaults(),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class)
        .hasMessage(
            "Public badge data is refreshed on a 24-hour cycle, so the badge cannot be shown until that refresh has published current data.");
  }

  @Test
  void snapshotServicePutsAssembledLanguagesOnTheSnapshotRegardlessOfPeriod() {
    MostUsedLanguagesAssembler assembler = mock(MostUsedLanguagesAssembler.class);
    BadgePublicFilter filter = mock(BadgePublicFilter.class);
    MostUsedLanguagesData data =
        new MostUsedLanguagesData(
            List.of(new LanguageShareItem("Go", "#00add8", 5, 1.0, 10_000)),
            null,
            1,
            1,
            LanguagesBadgeStatus.COMPLETE,
            false,
            OBSERVED);
    Repository repo = repo(1, false, false, true);
    when(repositories.list(false)).thenReturn(List.of(repo));
    when(assembler.assemble(List.of(repo), MostUsedLanguagesConfig.defaults())).thenReturn(data);
    BadgeMetricsSnapshotService service =
        new BadgeMetricsSnapshotService(
            repositories,
            filter,
            mock(BadgeOwnerMetricsFiller.class),
            mock(BadgeRepositoryMetricsFiller.class),
            mock(PortfolioSeriesBuilder.class),
            mock(TopRepositoriesAssembler.class),
            assembler);

    BadgeMetricsSnapshot admin =
        service.build(
            BadgeType.MOST_USED_LANGUAGES,
            MostUsedLanguagesConfig.defaults(),
            BadgeTheme.DARK,
            Period.D7,
            1L,
            null,
            0L,
            false);
    BadgeMetricsSnapshot pub =
        service.build(
            BadgeType.MOST_USED_LANGUAGES,
            MostUsedLanguagesConfig.defaults(),
            BadgeTheme.DARK,
            Period.ALL,
            1L,
            null,
            0L,
            true);

    assertThat(admin.languages()).isSameAs(data);
    assertThat(pub.languages()).isSameAs(data);
    assertThat(pub.ownerLogin()).isEqualTo("octo");
  }

  @Test
  void renderModelFactoryMapsDataFixedTitleOwnerAndOldestSnapshotDate() {
    BadgeRenderModelFactory factory =
        new BadgeRenderModelFactory(BadgeTestSupport.FIXED_CLOCK, embeds());
    MostUsedLanguagesData data =
        new MostUsedLanguagesData(
            List.of(new LanguageShareItem("Go", "#00add8", 5, 0.6, 6000)),
            new LanguageShareItem("Other", "#8b949e", 3, 0.4, 4000),
            2,
            3,
            LanguagesBadgeStatus.PARTIAL,
            true,
            OBSERVED);
    BadgeMetricsSnapshot snapshot =
        new BadgeMetricsSnapshot(
            BadgeType.MOST_USED_LANGUAGES,
            BadgeTheme.LIGHT,
            Period.D30,
            "octo",
            null,
            new MostUsedLanguagesConfig(5, false),
            Map.of(),
            Map.of(),
            List.of(),
            null,
            null,
            List.of(),
            0,
            0L,
            true,
            data);

    MostUsedLanguagesModel model = (MostUsedLanguagesModel) factory.from(snapshot);

    assertThat(model.title()).isEqualTo("Most used languages");
    assertThat(model.ownerLogin()).isEqualTo("octo");
    assertThat(model.showOwner()).isFalse();
    assertThat(model.dataDate()).isEqualTo("Dec 9, 2026");
    assertThat(model.brandHref()).isEqualTo("http://localhost:8082/octo");
    assertThat(model.languages()).hasSize(1);
    assertThat(model.other().hundredths()).isEqualTo(4000);
    assertThat(model.coveredRepositories()).isEqualTo(2);
    assertThat(model.eligibleRepositories()).isEqualTo(3);
    assertThat(model.status()).isEqualTo(LanguagesBadgeStatus.PARTIAL);
    assertThat(model.stale()).isTrue();
  }

  @Test
  void renderModelLeavesDateBlankWithoutAnyUsedSnapshot() {
    BadgeRenderModelFactory factory =
        new BadgeRenderModelFactory(BadgeTestSupport.FIXED_CLOCK, embeds());
    BadgeMetricsSnapshot snapshot =
        new BadgeMetricsSnapshot(
            BadgeType.MOST_USED_LANGUAGES,
            BadgeTheme.LIGHT,
            Period.D30,
            "octo",
            null,
            MostUsedLanguagesConfig.defaults(),
            Map.of(),
            Map.of(),
            List.of(),
            null,
            null,
            List.of(),
            0,
            0L,
            true);
    MostUsedLanguagesModel model = (MostUsedLanguagesModel) factory.from(snapshot);
    assertThat(model.dataDate()).isEmpty();
    assertThat(model.hasData()).isFalse();
  }

  @Test
  void embedMarkdownUsesLanguagesAltTextForLightAndAutoThemes() {
    EmbedCodeExporter exporter = embeds();
    String light = exporter.markdown(badge(BadgeTheme.LIGHT));
    assertThat(light)
        .startsWith("[![Most used languages](")
        .contains("/api/v1/badges/lang1/image.svg?theme=light")
        .endsWith("](http://localhost:8082/go/lang1)");
    assertThat(exporter.markdown(badge(BadgeTheme.AUTO)))
        .contains("alt=\"Most used languages\"")
        .contains("prefers-color-scheme: dark");
  }

  @Test
  void redirectGoesToOwnerPage() {
    BadgeRedirectDestination destination = new BadgeRedirectDestination(repositories);
    assertThat(destination.resolve(badge(BadgeTheme.LIGHT), "https://app.example").toString())
        .isEqualTo("https://app.example/octo");
  }

  private static BadgeRecord badge(BadgeTheme theme) {
    return new BadgeRecord(
        9L,
        "lang1",
        1L,
        null,
        null,
        BadgeType.MOST_USED_LANGUAGES,
        theme,
        Period.D30,
        "{}",
        true,
        0,
        0,
        0,
        Instant.EPOCH,
        Instant.EPOCH);
  }

  private static EmbedCodeExporter embeds() {
    return new EmbedCodeExporter(
        new AppSettings("UTC", "http://localhost:8082", null),
        new BadgesSettings(null, 100, Duration.ofMinutes(1), 1000, 30));
  }

  private static Repository repo(long id, boolean fork, boolean archived, boolean tracking) {
    return new Repository(
        id,
        id,
        1L,
        "r" + id,
        "octo/r" + id,
        "",
        "PUBLIC",
        "main",
        "Java",
        fork,
        archived,
        1,
        1,
        1,
        0,
        1,
        tracking,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        null,
        null,
        Instant.EPOCH,
        Instant.EPOCH);
  }

  private static Repository repoOf(long id, long ownerId, boolean tracking) {
    return new Repository(
        id,
        id,
        ownerId,
        "r" + id,
        "x/r" + id,
        "",
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        1,
        1,
        1,
        0,
        1,
        tracking,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        null,
        null,
        Instant.EPOCH,
        Instant.EPOCH);
  }
}
