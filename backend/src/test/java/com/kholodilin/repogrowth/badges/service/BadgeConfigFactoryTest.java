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
}
