package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class PortfolioChartLabelsTest {

  @Test
  void yLabelsClampLevelsAndFormatThousands() {
    assertThat(PortfolioChartLabels.yLabels(null, false)).isEmpty();
    assertThat(PortfolioChartLabels.yLabels(List.of(), true)).isEmpty();

    List<ChartPoint> levels =
        List.of(
            new ChartPoint(LocalDate.of(2024, 1, 1), 2500),
            new ChartPoint(LocalDate.of(2024, 1, 2), 500));
    assertThat(PortfolioChartLabels.yLabels(levels, false)).containsExactly("0", "1.3k", "2.5k");

    List<ChartPoint> negativeGains =
        List.of(
            new ChartPoint(LocalDate.of(2024, 1, 1), -40),
            new ChartPoint(LocalDate.of(2024, 1, 2), -5));
    assertThat(PortfolioChartLabels.yLabels(negativeGains, true))
        .containsExactly("-40", "-20", "0");

    List<ChartPoint> flatZero = List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 0));
    assertThat(PortfolioChartLabels.yLabels(flatZero, false)).containsExactly("0", "1");
  }

  @Test
  void portfolioXLabelsSpaceInnerTicksWithoutCollidingWithEnds() {
    List<ChartPoint> points =
        IntStream.range(0, 10)
            .mapToObj(i -> new ChartPoint(LocalDate.of(2024, 1, 1).plusDays(i), i))
            .toList();

    List<String> labels =
        PortfolioChartLabels.portfolioXLabels(Period.D7, PortfolioGrowthGrouping.DAILY, points);

    assertThat(labels).hasSize(10);
    assertThat(labels.getFirst()).isEqualTo("Jan 1");
    assertThat(labels.getLast()).isEqualTo("Jan 10");
    assertThat(labels.stream().filter(label -> !label.isEmpty()).count()).isGreaterThanOrEqualTo(3);
    assertThat(labels.stream().filter("Jan 1"::equals).count()).isEqualTo(1);
    assertThat(labels.stream().filter("Jan 10"::equals).count()).isEqualTo(1);
  }

  @Test
  void compactXLabelsRespectPeriodSteps() {
    List<ChartPoint> twenty =
        IntStream.range(0, 20)
            .mapToObj(i -> new ChartPoint(LocalDate.of(2024, 6, 1).plusDays(i), i))
            .toList();

    List<String> d7 = PortfolioChartLabels.xLabels(Period.D7, twenty);
    assertThat(d7).hasSize(20).doesNotContain("");

    List<String> d30 = PortfolioChartLabels.xLabels(Period.D30, twenty);
    assertThat(d30.get(0)).isEqualTo("1 Jun");
    assertThat(d30.get(4)).isEqualTo("5 Jun");
    assertThat(d30.get(3)).isEmpty();
  }
}
