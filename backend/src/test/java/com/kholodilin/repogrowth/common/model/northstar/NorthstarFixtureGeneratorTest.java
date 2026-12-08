package com.kholodilin.repogrowth.common.model.northstar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class NorthstarFixtureGeneratorTest {

  private final NorthstarFixtureGenerator generator = new NorthstarFixtureGenerator();

  @Test
  void fullCatalogHasSeventyOneReposWithContiguousOrdinals() {
    List<NorthstarCatalogEntry> catalog = generator.fullCatalog();
    assertThat(catalog).hasSize(71);
    assertThat(catalog.getFirst().ordinal()).isZero();
    assertThat(catalog.getLast().ordinal()).isEqualTo(70);
    assertThat(catalog.stream().map(NorthstarCatalogEntry::ordinal).distinct()).hasSize(71);
    assertThat(
            catalog.stream()
                .filter(e -> NorthstarFixtureGenerator.OWNER_LOGIN.equals(e.ownerLogin()))
                .count())
        .isEqualTo(12);
  }

  @Test
  void smallCatalogTrafficAndStatsRespectDayOverride() {
    NorthstarRepoSpec spec = generator.northstarRepos().getFirst();
    LocalDate today = LocalDate.of(2026, 12, 1);
    assertThat(generator.trafficDays(0, today, 3)).hasSize(3);
    assertThat(generator.statsDays(spec, today, 2)).hasSize(2);
    assertThat(generator.referrerSnapshots(0, today, 1))
        .hasSize(generator.referrers().size())
        .allMatch(row -> row.snapshotDate().equals(today.minusDays(0)));
    assertThat(generator.pathSnapshots(spec, 0, today, 1)).hasSize(4);
  }

  @Test
  void trafficFormulasUseExactCoefficients() {
    assertThat(NorthstarFixtureGenerator.viewsFor(0, 0)).isEqualTo(40);
    assertThat(NorthstarFixtureGenerator.viewsFor(2, 9)).isEqualTo(40 + 2 * 19 + 9 * 3);
    assertThat(NorthstarFixtureGenerator.clonesFor(3, 4)).isEqualTo(2 + 3 + 4 % 5);
    assertThat(NorthstarFixtureGenerator.clonesFor(3, 10)).isEqualTo(2 + 3 + 0);
  }

  @Test
  void referrerViewsSwitchCasesAndDayGrowth() {
    assertThat(NorthstarFixtureGenerator.referrerViews(2, 0, 0)).isEqualTo(40 + 2 * 3);
    assertThat(NorthstarFixtureGenerator.referrerViews(2, 6, 1)).isEqualTo(25 + 2 * 2 + 6 / 3);
    assertThat(NorthstarFixtureGenerator.referrerViews(2, 0, 2)).isEqualTo(10 + 2);
    assertThat(NorthstarFixtureGenerator.referrerViews(7, 0, 3)).isEqualTo(5 + 7 % 5);
    assertThat(NorthstarFixtureGenerator.referrerViews(4, 3, 9)).isEqualTo(8 + 4 + 3 / 3);
  }

  @Test
  void referrerUniquesCapAtViewsAndGrowWithDayIndex() {
    int views = NorthstarFixtureGenerator.referrerViews(5, 10, 2);
    int uniques = NorthstarFixtureGenerator.referrerUniques(5, 10, 2);
    assertThat(uniques).isEqualTo(Math.min(views, 6 + 5 % 4 + 10 / 5));
    assertThat(NorthstarFixtureGenerator.referrerUniques(0, 0, 3)).isEqualTo(3);
  }

  @Test
  void pathMetricsFollowIndexSpecificBases() {
    assertThat(NorthstarFixtureGenerator.pathViews(1, 8, 0)).isEqualTo(50 + 1 * 4 + 8 / 4);
    assertThat(NorthstarFixtureGenerator.pathViews(2, 0, 2)).isEqualTo(7 + 2);
    assertThat(NorthstarFixtureGenerator.pathViews(4, 0, 5)).isEqualTo(3);
    assertThat(NorthstarFixtureGenerator.pathUniques(3, 12, 1))
        .isEqualTo(Math.min(NorthstarFixtureGenerator.pathViews(3, 12, 1), 10 + 12 / 6));
    assertThat(NorthstarFixtureGenerator.pathUniques(2, 0, 0))
        .isEqualTo(Math.min(NorthstarFixtureGenerator.pathViews(2, 0, 0), 22 + 2));
  }

  @Test
  void rankAndStarThresholdsUseDocumentedBoundaries() {
    assertThat(NorthstarFixtureGenerator.rankFor(2, 5, 1))
        .isEqualTo(Math.min(50, Math.max(1, 35 - 5 + 2 % 6 + 1 * 2)));
    assertThat(NorthstarFixtureGenerator.nearestStarThreshold(9)).isEqualTo(10);
    assertThat(NorthstarFixtureGenerator.nearestStarThreshold(49)).isEqualTo(10);
    assertThat(NorthstarFixtureGenerator.nearestStarThreshold(50)).isEqualTo(50);
    assertThat(NorthstarFixtureGenerator.nearestStarThreshold(99)).isEqualTo(50);
    assertThat(NorthstarFixtureGenerator.nearestStarThreshold(100)).isEqualTo(100);
    assertThat(NorthstarFixtureGenerator.nearestStarThreshold(250)).isEqualTo(100);
  }

  @Test
  void directoryHelpersStayDeterministic() {
    assertThat(NorthstarFixtureGenerator.directoryOwnerLogin(0)).isEqualTo("atlas-01");
    assertThat(NorthstarFixtureGenerator.directoryTopics(0, 0))
        .containsExactly("observability", "metrics", "ops");
    assertThat(NorthstarFixtureGenerator.directoryTopics(1, 0).getFirst()).isEqualTo("data");
  }

  @Test
  void contributorSeedingAndGrowthEventsMatchOwnerRules() {
    NorthstarRepoSpec northstar = generator.northstarRepos().getFirst();
    LocalDate today = LocalDate.of(2026, 12, 1);
    assertThat(generator.contributorDays(northstar, today, 2)).hasSize(2);
    NorthstarRepoSpec orbit =
        new NorthstarRepoSpec(
            NorthstarFixtureGenerator.ORBIT_REPO_GITHUB_ID_BASE,
            NorthstarFixtureGenerator.ORBIT_OWNER_LOGIN,
            "beacon",
            false,
            "Go",
            42,
            4,
            3,
            1,
            List.of("ops", "alerts"));
    assertThat(generator.contributorDays(orbit, today, 2)).isEmpty();
    assertThat(generator.growthEvents(northstar, 0, today)).hasSize(8);
    assertThat(generator.growthEvents(northstar, 1, today)).hasSize(7);
    assertThat(generator.searchQueries(northstar)).hasSize(2);
    assertThat(generator.topicWatches(northstar)).hasSize(6);
  }
}
