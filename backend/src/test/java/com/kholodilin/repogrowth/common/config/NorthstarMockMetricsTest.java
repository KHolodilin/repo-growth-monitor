package com.kholodilin.repogrowth.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NorthstarMockMetricsTest {

  @Test
  void trafficFormulasUseExactCoefficients() {
    assertThat(NorthstarMockMetrics.viewsFor(0, 0)).isEqualTo(40);
    assertThat(NorthstarMockMetrics.viewsFor(2, 9)).isEqualTo(40 + 2 * 19 + 9 * 3);
    assertThat(NorthstarMockMetrics.clonesFor(3, 4)).isEqualTo(2 + 3 + 4 % 5);
    assertThat(NorthstarMockMetrics.clonesFor(3, 10)).isEqualTo(2 + 3 + 0);
  }

  @Test
  void referrerViewsSwitchCasesAndDayGrowth() {
    assertThat(NorthstarMockMetrics.referrerViews(2, 0, 0)).isEqualTo(40 + 2 * 3);
    assertThat(NorthstarMockMetrics.referrerViews(2, 6, 1)).isEqualTo(25 + 2 * 2 + 6 / 3);
    assertThat(NorthstarMockMetrics.referrerViews(2, 0, 2)).isEqualTo(10 + 2);
    assertThat(NorthstarMockMetrics.referrerViews(7, 0, 3)).isEqualTo(5 + 7 % 5);
    assertThat(NorthstarMockMetrics.referrerViews(4, 3, 9)).isEqualTo(8 + 4 + 3 / 3);
  }

  @Test
  void referrerUniquesCapAtViewsAndGrowWithDayIndex() {
    int views = NorthstarMockMetrics.referrerViews(5, 10, 2);
    int uniques = NorthstarMockMetrics.referrerUniques(5, 10, 2);
    assertThat(uniques).isEqualTo(Math.min(views, 6 + 5 % 4 + 10 / 5));
    assertThat(NorthstarMockMetrics.referrerUniques(0, 0, 3)).isEqualTo(3);
  }

  @Test
  void pathMetricsFollowIndexSpecificBases() {
    assertThat(NorthstarMockMetrics.pathViews(1, 8, 0)).isEqualTo(50 + 1 * 4 + 8 / 4);
    assertThat(NorthstarMockMetrics.pathViews(2, 0, 2)).isEqualTo(7 + 2);
    assertThat(NorthstarMockMetrics.pathViews(4, 0, 5)).isEqualTo(3);
    assertThat(NorthstarMockMetrics.pathUniques(3, 12, 1))
        .isEqualTo(Math.min(NorthstarMockMetrics.pathViews(3, 12, 1), 10 + 12 / 6));
    assertThat(NorthstarMockMetrics.pathUniques(2, 0, 0))
        .isEqualTo(Math.min(NorthstarMockMetrics.pathViews(2, 0, 0), 22 + 2));
  }

  @Test
  void rankAndStarThresholdsUseDocumentedBoundaries() {
    assertThat(NorthstarMockMetrics.rankFor(2, 5, 1))
        .isEqualTo(Math.min(50, Math.max(1, 35 - 5 + 2 % 6 + 1 * 2)));
    assertThat(NorthstarMockMetrics.nearestStarThreshold(9)).isEqualTo(10);
    assertThat(NorthstarMockMetrics.nearestStarThreshold(49)).isEqualTo(10);
    assertThat(NorthstarMockMetrics.nearestStarThreshold(50)).isEqualTo(50);
    assertThat(NorthstarMockMetrics.nearestStarThreshold(99)).isEqualTo(50);
    assertThat(NorthstarMockMetrics.nearestStarThreshold(100)).isEqualTo(100);
    assertThat(NorthstarMockMetrics.nearestStarThreshold(250)).isEqualTo(100);
  }

  @Test
  void directoryHelpersStayDeterministic() {
    assertThat(NorthstarMockMetrics.directoryOwnerLogin(0)).isEqualTo("atlas-01");
    assertThat(NorthstarMockMetrics.directoryTopics(0, 0))
        .containsExactly("observability", "metrics", "ops");
    assertThat(NorthstarMockMetrics.directoryTopics(1, 0).getFirst()).isEqualTo("data");
  }
}
