package com.kholodilin.repogrowth.badges.repository;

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
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BadgeConfigCodecTest {
  BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());

  @Test
  void roundTripsAllTypesAndDefaultsOnBlank() {
    assertThat(codec.read(BadgeType.PROFILE, null)).isEqualTo(ProfileBadgeConfig.defaults());
    assertThat(codec.read(BadgeType.REPOSITORY, " ")).isEqualTo(RepositoryBadgeConfig.defaults());
    assertThat(codec.read(BadgeType.PORTFOLIO_GROWTH, "{}"))
        .isEqualTo(PortfolioGrowthConfig.defaults());
    assertThat(codec.read(BadgeType.VIEW_COUNTER, "{}")).isEqualTo(ViewCounterConfig.defaults());
    assertThat(codec.read(BadgeType.TOP_REPOSITORIES, "{}"))
        .isEqualTo(TopRepositoriesConfig.defaults());

    ProfileBadgeConfig profile =
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT,
            List.of(BadgeMetric.STARS, BadgeMetric.PROFILE_VIEWS),
            false,
            false,
            true,
            false);
    assertThat(codec.read(BadgeType.PROFILE, codec.write(profile))).isEqualTo(profile);

    RepositoryBadgeConfig repo =
        new RepositoryBadgeConfig(
            BadgeFormat.STATISTICS_CARD, List.of(BadgeMetric.VIEWS), true, true, false);
    assertThat(codec.read(BadgeType.REPOSITORY, codec.write(repo))).isEqualTo(repo);

    assertThat(codec.read(BadgeType.PORTFOLIO_GROWTH, "{\"mode\":\"STARS_GAINED_PER_DAY\"}"))
        .isEqualTo(
            new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY, true));

    TopRepositoriesConfig top =
        new TopRepositoriesConfig(
            4,
            TopRepositoriesConfig.SelectionMode.MANUAL,
            BadgeMetric.VIEWS,
            List.of(1L, 2L),
            false,
            false,
            false,
            false,
            false,
            true,
            false,
            true);
    assertThat(codec.read(BadgeType.TOP_REPOSITORIES, codec.write(top))).isEqualTo(top);

    ViewCounterConfig views = new ViewCounterConfig("Hits");
    assertThat(codec.read(BadgeType.VIEW_COUNTER, codec.write(views))).isEqualTo(views);
  }

  @Test
  void readsOptionalAdminName() {
    ProfileBadgeConfig profile = ProfileBadgeConfig.defaults();
    String raw = codec.write(profile, "Widget A");
    assertThat(codec.readName(raw)).isEqualTo("Widget A");
    assertThat(codec.read(BadgeType.PROFILE, raw)).isEqualTo(profile);
    assertThat(codec.readName(null)).isNull();
    assertThat(codec.readName(" ")).isNull();
    assertThat(codec.readName("{\"name\":\"  \"}")).isNull();
  }

  @Test
  void roundTripsPortfolioMetricAndBlankDefaults() {
    PortfolioGrowthConfig views =
        new PortfolioGrowthConfig(PortfolioGrowthConfig.Mode.TOTAL_STARS, false, BadgeMetric.VIEWS);
    assertThat(codec.read(BadgeType.PORTFOLIO_GROWTH, codec.write(views))).isEqualTo(views);
    assertThat(codec.read(BadgeType.PORTFOLIO_GROWTH, null))
        .isEqualTo(PortfolioGrowthConfig.defaults());
    assertThat(codec.read(BadgeType.TOP_REPOSITORIES, " "))
        .isEqualTo(TopRepositoriesConfig.defaults());
    assertThat(codec.read(BadgeType.VIEW_COUNTER, null)).isEqualTo(ViewCounterConfig.defaults());
  }

  @Test
  void rejectsInvalidEnums() {
    assertThatThrownBy(() -> codec.read(BadgeType.PORTFOLIO_GROWTH, "{\"mode\":\"NOPE\"}"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> codec.read(BadgeType.TOP_REPOSITORIES, "{\"selectionMode\":\"NOPE\"}"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void appliesFallbacksForSparseJson() {
    assertThat(codec.read(BadgeType.PROFILE, "{\"metrics\":null}"))
        .isInstanceOf(ProfileBadgeConfig.class);
    assertThat(codec.read(BadgeType.REPOSITORY, "{}")).isInstanceOf(RepositoryBadgeConfig.class);
    assertThat(codec.read(BadgeType.VIEW_COUNTER, "{\"label\":null}"))
        .isEqualTo(ViewCounterConfig.defaults());
    assertThat(codec.read(BadgeType.VIEW_COUNTER, "{\"label\":\"  \"}"))
        .isEqualTo(ViewCounterConfig.defaults());
    assertThat(
            codec.read(
                BadgeType.TOP_REPOSITORIES,
                "{\"rankBy\":null,\"repositoryIds\":null,\"count\":null}"))
        .isInstanceOf(TopRepositoriesConfig.class);
    assertThat(codec.read(BadgeType.TOP_REPOSITORIES, "{\"repositoryIds\":[1,2]}"))
        .isInstanceOf(TopRepositoriesConfig.class);
  }
}
