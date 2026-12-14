package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.service.BadgePublicationDependencyResolver.Module;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BadgePublicationDependencyResolverTest {
  private RepositoryService repositories;
  private BadgePublicationDependencyResolver resolver;
  private Repository repository;

  @BeforeEach
  void setUp() {
    repositories = mock(RepositoryService.class);
    resolver = new BadgePublicationDependencyResolver(repositories);
    repository = repository(10L, false, false);
    when(repositories.list(false)).thenReturn(List.of(repository, repository(11L, false, false)));
  }

  @Test
  void resolvesRepositoryAndAggregateMetricSourcesSeparately() {
    RepositoryBadgeConfig repositoryConfig =
        new RepositoryBadgeConfig(
            BadgeFormat.COMPACT, List.of(BadgeMetric.STARS, BadgeMetric.VIEWS), false, false, true);
    assertThat(
            affected(
                BadgeType.REPOSITORY,
                repositoryConfig,
                10L,
                Set.of(Module.DASHBOARD, Module.STATS, Module.TRAFFIC),
                Set.of(Module.DASHBOARD, Module.STATS)))
        .containsExactly(Module.TRAFFIC);

    ProfileBadgeConfig profile =
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT,
            List.of(BadgeMetric.VIEWS, BadgeMetric.PROFILE_VIEWS),
            false,
            false,
            true,
            true);
    assertThat(
            affected(
                BadgeType.PROFILE,
                profile,
                null,
                Set.of(Module.DASHBOARD, Module.TRAFFIC),
                Set.of(Module.DASHBOARD)))
        .containsExactly(Module.TRAFFIC);

    ProfileBadgeConfig repositoryCount =
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT, List.of(BadgeMetric.REPOSITORIES), false, false, false, true);
    assertThat(
            affected(BadgeType.PROFILE, repositoryCount, null, Set.of(Module.DASHBOARD), Set.of()))
        .containsExactly(Module.DASHBOARD);
  }

  @Test
  void starsGainedAndTopImplicitFieldsDependOnStats() {
    PortfolioGrowthConfig gained =
        new PortfolioGrowthConfig(
            PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true, BadgeMetric.STARS_GAINED);
    assertThat(
            affected(
                BadgeType.PORTFOLIO_GROWTH,
                gained,
                null,
                Set.of(Module.DASHBOARD, Module.STATS),
                Set.of(Module.DASHBOARD)))
        .containsExactly(Module.STATS);

    TopRepositoriesConfig top = top(TopRepositoriesConfig.SelectionMode.AUTOMATIC, List.of());
    assertThat(resolver.sourceGroups(top))
        .containsExactly(Set.of(Module.DASHBOARD, Module.STATS, Module.TRAFFIC));
    assertThat(
            affected(
                BadgeType.TOP_REPOSITORIES,
                top,
                null,
                Set.of(Module.DASHBOARD, Module.STATS, Module.TRAFFIC),
                Set.of(Module.DASHBOARD, Module.TRAFFIC)))
        .containsExactly(Module.STATS);
  }

  @Test
  void topAutomaticUsesAllFilteredCandidatesAndManualUsesSelection() {
    TopRepositoriesConfig automatic = top(TopRepositoriesConfig.SelectionMode.AUTOMATIC, List.of());
    assertThat(resolver.candidates(BadgeType.TOP_REPOSITORIES, automatic, 1L, null))
        .extracting(Repository::id)
        .containsExactly(10L, 11L);

    TopRepositoriesConfig manual = top(TopRepositoriesConfig.SelectionMode.MANUAL, List.of(11L));
    assertThat(
            resolver.affectedModules(
                BadgeType.TOP_REPOSITORIES,
                manual,
                null,
                repository,
                module -> true,
                module -> false))
        .isEmpty();

    Repository archived = repository(12L, true, false);
    assertThat(resolver.includes(BadgeType.TOP_REPOSITORIES, automatic, null, archived)).isFalse();
  }

  @Test
  void remainingBadgeTypesAndForkFiltersCoverUnusedBranches() {
    assertThat(
            resolver.sourceGroups(
                com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig.defaults()))
        .isEmpty();
    assertThat(
            resolver.includes(
                BadgeType.VIEW_COUNTER,
                com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig.defaults(),
                null,
                repository))
        .isFalse();
    assertThat(
            resolver.includes(
                BadgeType.MOST_USED_LANGUAGES,
                com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig.defaults(),
                null,
                repository))
        .isTrue();
    assertThat(
            resolver.includes(
                BadgeType.REPOSITORY,
                new RepositoryBadgeConfig(
                    BadgeFormat.COMPACT, List.of(BadgeMetric.STARS), false, false, true),
                null,
                repository))
        .isFalse();
    assertThat(
            resolver.includes(
                BadgeType.PROFILE,
                new PortfolioGrowthConfig(
                    PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY,
                    true,
                    BadgeMetric.STARS_GAINED),
                null,
                repository))
        .isFalse();

    TopRepositoriesConfig forksHidden =
        new TopRepositoriesConfig(
            3,
            TopRepositoriesConfig.SelectionMode.AUTOMATIC,
            BadgeMetric.STARS,
            List.of(),
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            true);
    Repository fork = repository(13L, false, true);
    assertThat(resolver.includes(BadgeType.TOP_REPOSITORIES, forksHidden, null, fork)).isFalse();
    assertThat(resolver.sourceGroups(forksHidden))
        .containsExactly(Set.of(Module.DASHBOARD, Module.STATS));
    assertThat(
            resolver.affectedModules(
                BadgeType.REPOSITORY,
                new RepositoryBadgeConfig(
                    BadgeFormat.COMPACT, List.of(BadgeMetric.STARS), false, false, true),
                99L,
                repository,
                module -> true,
                module -> false))
        .isEmpty();
  }

  private Set<Module> affected(
      BadgeType type,
      com.kholodilin.repogrowth.badges.model.config.BadgeConfig config,
      Long repositoryId,
      Set<Module> current,
      Set<Module> proposed) {
    return resolver.affectedModules(
        type, config, repositoryId, repository, current::contains, proposed::contains);
  }

  private static TopRepositoriesConfig top(
      TopRepositoriesConfig.SelectionMode mode, List<Long> ids) {
    return new TopRepositoriesConfig(
        3, mode, BadgeMetric.VIEWS, ids, true, true, true, true, true, true, true, true);
  }

  private static Repository repository(long id, boolean archived, boolean fork) {
    return new Repository(
        id,
        id,
        1L,
        "r" + id,
        "owner/r" + id,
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
        true,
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
