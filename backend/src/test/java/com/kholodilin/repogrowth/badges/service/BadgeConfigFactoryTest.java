package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;

class BadgeConfigFactoryTest {
  BadgeConfigFactory factory = new BadgeConfigFactory();

  @Test
  void buildsAllTypesWithDefaultsAndExplicitValues() {
    assertThat(
            factory.create(
                BadgeType.PROFILE,
                null,
                List.of("STARS"),
                null,
                null,
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null))
        .isInstanceOf(ProfileBadgeConfig.class)
        .satisfies(c -> {
          ProfileBadgeConfig p = (ProfileBadgeConfig) c;
          assertThat(p.format()).isEqualTo(BadgeFormat.STATISTICS_CARD);
          assertThat(p.includeProfileViews()).isTrue();
          assertThat(p.showChange()).isTrue();
        });

    assertThat(
            factory.create(
                BadgeType.REPOSITORY,
                "COMPACT",
                List.of("VIEWS"),
                false,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null))
        .isInstanceOf(RepositoryBadgeConfig.class);

    assertThat(
            factory.create(
                BadgeType.PORTFOLIO_GROWTH,
                null,
                null,
                null,
                null,
                null,
                null,
                "STARS_GAINED_PER_DAY",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null))
        .isEqualTo(
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true));

    assertThat(
            factory.create(
                BadgeType.PORTFOLIO_GROWTH,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null))
        .isEqualTo(PortfolioGrowthConfig.defaults());

    assertThat(
            factory.create(
                BadgeType.PORTFOLIO_GROWTH,
                null,
                List.of("VIEWS"),
                null,
                null,
                null,
                null,
                "TOTAL_STARS",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null))
        .isEqualTo(
            new PortfolioGrowthConfig(
                PortfolioGrowthConfig.Mode.TOTAL_STARS, true, BadgeMetric.VIEWS));

    TopRepositoriesConfig top =
        (TopRepositoriesConfig)
            factory.create(
                BadgeType.TOP_REPOSITORIES,
                null,
                null,
                null,
                true,
                null,
                null,
                null,
                10,
                "MANUAL",
                "VIEWS",
                List.of(1L, 2L),
                false,
                false,
                null,
                null,
                false,
                false,
                null);
    assertThat(top.count()).isEqualTo(10);
    assertThat(top.selectionMode()).isEqualTo(TopRepositoriesConfig.SelectionMode.MANUAL);
    assertThat(top.rankBy()).isEqualTo(BadgeMetric.VIEWS);
    assertThat(top.repositoryIds()).containsExactly(1L, 2L);

    assertThat(
            factory.create(
                BadgeType.VIEW_COUNTER,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "Hits"))
        .isEqualTo(new ViewCounterConfig("Hits"));
  }

  @Test
  void wrapsIllegalArgumentsAsValidation() {
    assertThatThrownBy(() ->
            factory.create(
                BadgeType.PORTFOLIO_GROWTH,
                null,
                null,
                null,
                null,
                null,
                null,
                "NOPE",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void nullMetricsListBecomesEmptyAndTopDefaultsCount() {
    ProfileBadgeConfig profile =
        (ProfileBadgeConfig)
            factory.create(
                BadgeType.PROFILE,
                "STATISTICS_CARD",
                null,
                true,
                true,
                false,
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(profile.metrics()).isEmpty();

    TopRepositoriesConfig top =
        (TopRepositoriesConfig)
            factory.create(
                BadgeType.TOP_REPOSITORIES,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(top.count()).isEqualTo(TopRepositoriesConfig.DEFAULT_COUNT);
  }

  @Test
  void profileBooleanDefaultsAndExplicitFalseArePreserved() {
    ProfileBadgeConfig defaults =
        (ProfileBadgeConfig)
            factory.create(
                BadgeType.PROFILE,
                "  ",
                List.of("FORKS", "STARS"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(defaults.format()).isEqualTo(BadgeFormat.DEFAULT);
    assertThat(defaults.metrics()).containsExactly(BadgeMetric.FORKS, BadgeMetric.STARS);
    assertThat(defaults.showChange()).isTrue();
    assertThat(defaults.showMiniCharts()).isTrue();
    assertThat(defaults.includeProfileViews()).isFalse();
    assertThat(defaults.showOwner()).isTrue();

    ProfileBadgeConfig explicitFalse =
        (ProfileBadgeConfig)
            factory.create(
                BadgeType.PROFILE,
                "COMPACT",
                List.of("WATCHERS"),
                false,
                false,
                false,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(explicitFalse.format()).isEqualTo(BadgeFormat.COMPACT);
    assertThat(explicitFalse.metrics()).containsExactly(BadgeMetric.WATCHERS);
    assertThat(explicitFalse.showChange()).isFalse();
    assertThat(explicitFalse.showMiniCharts()).isFalse();
    assertThat(explicitFalse.includeProfileViews()).isFalse();
    assertThat(explicitFalse.showOwner()).isFalse();

    ProfileBadgeConfig explicitTrue =
        (ProfileBadgeConfig)
            factory.create(
                BadgeType.PROFILE,
                "STATISTICS_CARD",
                List.of("STARS"),
                true,
                true,
                true,
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(explicitTrue.showChange()).isTrue();
    assertThat(explicitTrue.showMiniCharts()).isTrue();
    assertThat(explicitTrue.includeProfileViews()).isTrue();
    assertThat(explicitTrue.showOwner()).isTrue();
  }

  @Test
  void repositoryBooleanDefaultsAndExplicitFalseArePreserved() {
    RepositoryBadgeConfig defaults =
        (RepositoryBadgeConfig)
            factory.create(
                BadgeType.REPOSITORY,
                null,
                List.of("VIEWS"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(defaults.format()).isEqualTo(BadgeFormat.DEFAULT);
    assertThat(defaults.metrics()).containsExactly(BadgeMetric.VIEWS);
    assertThat(defaults.showChange()).isTrue();
    assertThat(defaults.showMiniCharts()).isTrue();
    assertThat(defaults.showOwner()).isTrue();

    RepositoryBadgeConfig explicitFalse =
        (RepositoryBadgeConfig)
            factory.create(
                BadgeType.REPOSITORY,
                "COMPACT",
                List.of("CLONES"),
                false,
                false,
                null,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(explicitFalse.showChange()).isFalse();
    assertThat(explicitFalse.showMiniCharts()).isFalse();
    assertThat(explicitFalse.showOwner()).isFalse();
  }

  @Test
  void portfolioShowOwnerAndMetricFallbackArePreserved() {
    PortfolioGrowthConfig hiddenOwner =
        (PortfolioGrowthConfig)
            factory.create(
                BadgeType.PORTFOLIO_GROWTH,
                null,
                List.of(),
                null,
                null,
                null,
                false,
                "TOTAL_STARS",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(hiddenOwner.showOwner()).isFalse();
    assertThat(hiddenOwner.metric()).isEqualTo(BadgeMetric.STARS);

    PortfolioGrowthConfig defaultOwner =
        (PortfolioGrowthConfig)
            factory.create(
                BadgeType.PORTFOLIO_GROWTH,
                null,
                List.of("FORKS"),
                null,
                null,
                null,
                null,
                "TOTAL_STARS",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(defaultOwner.showOwner()).isTrue();
    assertThat(defaultOwner.metric()).isEqualTo(BadgeMetric.FORKS);
  }

  @Test
  void topRepositoriesBooleanMatrixIsPreservedExactly() {
    TopRepositoriesConfig allNull =
        (TopRepositoriesConfig)
            factory.create(
                BadgeType.TOP_REPOSITORIES,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    assertThat(allNull.showDescription()).isTrue();
    assertThat(allNull.showLanguage()).isTrue();
    assertThat(allNull.showMiniCharts()).isTrue();
    assertThat(allNull.excludeArchived()).isTrue();
    assertThat(allNull.excludeForks()).isTrue();
    assertThat(allNull.showOwner()).isTrue();
    assertThat(allNull.showPortfolioTotal()).isTrue();
    assertThat(allNull.showComparisonBars()).isTrue();
    assertThat(allNull.repositoryIds()).isEmpty();
    assertThat(allNull.rankBy()).isEqualTo(BadgeMetric.STARS);

    TopRepositoriesConfig allFalse =
        (TopRepositoriesConfig)
            factory.create(
                BadgeType.TOP_REPOSITORIES,
                null,
                null,
                null,
                false,
                null,
                false,
                null,
                5,
                "AUTOMATIC",
                "FORKS",
                List.of(9L),
                false,
                false,
                false,
                false,
                false,
                false,
                null);
    assertThat(allFalse.showMiniCharts()).isFalse();
    assertThat(allFalse.showOwner()).isFalse();
    assertThat(allFalse.showDescription()).isFalse();
    assertThat(allFalse.showLanguage()).isFalse();
    assertThat(allFalse.showPortfolioTotal()).isFalse();
    assertThat(allFalse.showComparisonBars()).isFalse();
    assertThat(allFalse.excludeArchived()).isFalse();
    assertThat(allFalse.excludeForks()).isFalse();
    assertThat(allFalse.rankBy()).isEqualTo(BadgeMetric.FORKS);
    assertThat(allFalse.repositoryIds()).containsExactly(9L);
  }
}
