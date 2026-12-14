package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.catalog.model.GitHubOwner;
import com.kholodilin.repogrowth.catalog.model.OwnerType;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BadgeConfigValidatorTest {
  RepositoryService repositories;
  PublicationService publication;
  BadgeConfigValidator validator;

  @BeforeEach
  void setUp() {
    repositories = mock(RepositoryService.class);
    publication = mock(PublicationService.class);
    validator =
        new BadgeConfigValidator(
            repositories,
            new BadgePublicationConfigValidator(
                publication, new BadgePublicationDependencyResolver(repositories)));
    when(repositories.owner(1L))
        .thenReturn(
            new GitHubOwner(
                1L, 1L, "owner", OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH));
    when(repositories.get(10L)).thenReturn(repo(10L, 1L));
    when(repositories.get(11L)).thenReturn(repo(11L, 1L));
    when(repositories.get(12L)).thenReturn(repo(12L, 1L));
    when(repositories.get(13L)).thenReturn(repo(13L, 1L));
    when(repositories.get(14L)).thenReturn(repo(14L, 1L));
    when(repositories.get(99L)).thenReturn(repo(99L, 2L));
    when(repositories.list(false))
        .thenReturn(
            List.of(
                repo(10L, 1L),
                repo(11L, 1L),
                repo(12L, 1L),
                repo(13L, 1L),
                repo(14L, 1L),
                repo(99L, 2L)));
    when(publication.allows(anyLong(), any(PublicationService.Module.class))).thenReturn(true);
  }

  @Test
  void parsersAndHappyPaths() {
    assertThat(validator.requirePeriod("30d")).isEqualTo(Period.D30);
    assertThat(validator.requireTheme("DARK")).isEqualTo(BadgeTheme.DARK);
    assertThat(validator.requireType("PROFILE")).isEqualTo(BadgeType.PROFILE);
    assertThatThrownBy(() -> validator.requirePeriod("1d")).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> validator.requireTheme("neon")).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> validator.requireType("X")).isInstanceOf(ApiException.class);

    validator.validate(
        BadgeType.PROFILE,
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT, List.of(BadgeMetric.STARS), false, false, true, true),
        1L,
        null,
        Period.D30);
    validator.validate(
        BadgeType.REPOSITORY,
        new RepositoryBadgeConfig(
            BadgeFormat.STATISTICS_CARD,
            List.of(BadgeMetric.STARS, BadgeMetric.VIEWS),
            true,
            true,
            true),
        1L,
        10L,
        Period.D30);
    validator.validate(
        BadgeType.REPOSITORY,
        new RepositoryBadgeConfig(
            BadgeFormat.STATISTICS_CARD,
            List.of(
                BadgeMetric.STARS,
                BadgeMetric.FORKS,
                BadgeMetric.WATCHERS,
                BadgeMetric.UNIQUE_CONTRIBUTORS,
                BadgeMetric.VIEWS,
                BadgeMetric.VISITORS,
                BadgeMetric.CLONES,
                BadgeMetric.UNIQUE_CLONERS),
            true,
            true,
            true),
        1L,
        10L,
        Period.D30);
    validator.validate(
        BadgeType.PORTFOLIO_GROWTH, PortfolioGrowthConfig.defaults(), 1L, null, Period.ALL);
    validator.validate(
        BadgeType.TOP_REPOSITORIES, TopRepositoriesConfig.defaults(), 1L, null, Period.D30);
    validator.validate(
        BadgeType.TOP_REPOSITORIES,
        new TopRepositoriesConfig(
            4,
            TopRepositoriesConfig.SelectionMode.MANUAL,
            BadgeMetric.STARS,
            List.of(10L, 11L),
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            true),
        1L,
        null,
        Period.D30);
    validator.validate(BadgeType.VIEW_COUNTER, ViewCounterConfig.defaults(), 1L, null, Period.D30);
  }

  @Test
  void rejectsScopeMetricAndTopSelectionErrors() {
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.PROFILE, ProfileBadgeConfig.defaults(), 1L, 10L, Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.REPOSITORY, RepositoryBadgeConfig.defaults(), 1L, null, Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.REPOSITORY, RepositoryBadgeConfig.defaults(), 1L, 99L, Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.REPOSITORY,
                new RepositoryBadgeConfig(
                    BadgeFormat.COMPACT, List.of(BadgeMetric.PROFILE_VIEWS), false, false, true),
                1L,
                10L,
                Period.D30))
        .isInstanceOf(ApiException.class);

    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.PORTFOLIO_GROWTH, PortfolioGrowthConfig.defaults(), 1L, 10L, Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.TOP_REPOSITORIES, TopRepositoriesConfig.defaults(), 1L, 10L, Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.TOP_REPOSITORIES,
                new TopRepositoriesConfig(
                    7,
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
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.TOP_REPOSITORIES,
                new TopRepositoriesConfig(
                    6,
                    TopRepositoriesConfig.SelectionMode.AUTOMATIC,
                    BadgeMetric.REPOSITORIES,
                    List.of(),
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.TOP_REPOSITORIES,
                new TopRepositoriesConfig(
                    6,
                    TopRepositoriesConfig.SelectionMode.MANUAL,
                    BadgeMetric.STARS,
                    List.of(),
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.TOP_REPOSITORIES,
                new TopRepositoriesConfig(
                    4,
                    TopRepositoriesConfig.SelectionMode.MANUAL,
                    BadgeMetric.STARS,
                    List.of(10L, 10L),
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.TOP_REPOSITORIES,
                new TopRepositoriesConfig(
                    4,
                    TopRepositoriesConfig.SelectionMode.MANUAL,
                    BadgeMetric.STARS,
                    List.of(10L, 11L, 12L, 13L, 14L),
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.TOP_REPOSITORIES,
                new TopRepositoriesConfig(
                    4,
                    TopRepositoriesConfig.SelectionMode.MANUAL,
                    BadgeMetric.STARS,
                    List.of(99L),
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.VIEW_COUNTER, ViewCounterConfig.defaults(), 1L, 10L, Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.PROFILE,
                new ProfileBadgeConfig(BadgeFormat.COMPACT, List.of(), false, false, false, true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.PROFILE,
                new ProfileBadgeConfig(
                    BadgeFormat.COMPACT,
                    List.of(
                        BadgeMetric.STARS,
                        BadgeMetric.FORKS,
                        BadgeMetric.WATCHERS,
                        BadgeMetric.VIEWS,
                        BadgeMetric.VISITORS,
                        BadgeMetric.UNIQUE_CLONERS,
                        BadgeMetric.REPOSITORIES),
                    false,
                    false,
                    false,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    validator.validate(
        BadgeType.PROFILE,
        new ProfileBadgeConfig(
            BadgeFormat.STATISTICS_CARD,
            List.of(
                BadgeMetric.STARS,
                BadgeMetric.FORKS,
                BadgeMetric.WATCHERS,
                BadgeMetric.UNIQUE_CONTRIBUTORS,
                BadgeMetric.PROFILE_VIEWS,
                BadgeMetric.REPOSITORIES,
                BadgeMetric.VIEWS,
                BadgeMetric.VISITORS,
                BadgeMetric.CLONES,
                BadgeMetric.UNIQUE_CLONERS),
            false,
            false,
            true,
            true),
        1L,
        null,
        Period.D30);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.PROFILE,
                new ProfileBadgeConfig(
                    BadgeFormat.STATISTICS_CARD,
                    List.of(
                        BadgeMetric.STARS,
                        BadgeMetric.FORKS,
                        BadgeMetric.WATCHERS,
                        BadgeMetric.UNIQUE_CONTRIBUTORS,
                        BadgeMetric.PROFILE_VIEWS,
                        BadgeMetric.REPOSITORIES,
                        BadgeMetric.VIEWS,
                        BadgeMetric.VISITORS,
                        BadgeMetric.CLONES,
                        BadgeMetric.UNIQUE_CLONERS,
                        BadgeMetric.STARS_GAINED),
                    false,
                    false,
                    true,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.PROFILE,
                new ProfileBadgeConfig(
                    BadgeFormat.COMPACT,
                    List.of(BadgeMetric.STARS, BadgeMetric.STARS),
                    false,
                    false,
                    false,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.PROFILE,
                new ProfileBadgeConfig(
                    BadgeFormat.COMPACT,
                    List.of(BadgeMetric.STARS_GAINED),
                    false,
                    false,
                    false,
                    true),
                1L,
                null,
                Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.PROFILE, PortfolioGrowthConfig.defaults(), 1L, null, Period.D30))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> validator.validate(BadgeType.PROFILE, null, 1L, null, Period.D30))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void rejectsForbiddenSourcesButAllowsIndependentProfileViews() {
    when(publication.allows(10L, PublicationService.Module.TRAFFIC)).thenReturn(false);
    assertThatThrownBy(() ->
            validator.validate(
                BadgeType.REPOSITORY,
                new RepositoryBadgeConfig(
                    BadgeFormat.COMPACT, List.of(BadgeMetric.VIEWS), false, false, true),
                1L,
                10L,
                Period.D30))
        .isInstanceOf(ApiException.class)
        .hasMessage(
            "Public badge data is refreshed on a 24-hour cycle, so the badge cannot be shown until that refresh has published current data.");

    validator.validate(
        BadgeType.PROFILE,
        new ProfileBadgeConfig(
            BadgeFormat.COMPACT, List.of(BadgeMetric.PROFILE_VIEWS), false, false, true, true),
        1L,
        null,
        Period.D30);
  }

  private static Repository repo(long id, long ownerId) {
    return new Repository(
        id,
        id,
        ownerId,
        "repo",
        "owner/repo",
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
        0,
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
