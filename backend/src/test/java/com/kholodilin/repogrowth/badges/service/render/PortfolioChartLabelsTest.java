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

    assertThat(PortfolioChartLabels.xLabels(Period.ALL, null)).isEmpty();
    assertThat(PortfolioChartLabels.xLabels(Period.ALL, List.of())).isEmpty();
    List<ChartPoint> year =
        IntStream.range(0, 12)
            .mapToObj(i -> new ChartPoint(LocalDate.of(2024, 1, 1).plusMonths(i), i))
            .toList();
    List<String> all = PortfolioChartLabels.xLabels(Period.ALL, year);
    assertThat(all.getFirst()).isEqualTo("Jan 2024");
    assertThat(all.getLast()).isEqualTo("Dec 2024");
  }

  @Test
  void yLabelsClampPositiveMinsForLevelsAndGainsAndFormatExactThousands() {
    List<ChartPoint> positiveLevels =
        List.of(
            new ChartPoint(LocalDate.of(2024, 2, 1), 1000),
            new ChartPoint(LocalDate.of(2024, 2, 2), 2000));
    assertThat(PortfolioChartLabels.yLabels(positiveLevels, false))
        .containsExactly("0", "1k", "2k");
    assertThat(PortfolioChartLabels.yLabels(positiveLevels, true)).containsExactly("0", "1k", "2k");

    List<ChartPoint> flatPositive = List.of(new ChartPoint(LocalDate.of(2024, 2, 1), 7));
    // min clamps to 0 while max stays 7, so the axis still emits three ticks
    assertThat(PortfolioChartLabels.yLabels(flatPositive, false)).containsExactly("0", "3", "7");

    List<ChartPoint> nearThousand =
        List.of(
            new ChartPoint(LocalDate.of(2024, 2, 1), 0),
            new ChartPoint(LocalDate.of(2024, 2, 2), 1500));
    assertThat(PortfolioChartLabels.yLabels(nearThousand, false))
        .containsExactly("0", "750", "1.5k");
  }

  @Test
  void portfolioXLabelsCoverGroupingsPeriodsAndSinglePoint() {
    List<ChartPoint> single = List.of(new ChartPoint(LocalDate.of(2024, 3, 5), 1));
    assertThat(
            PortfolioChartLabels.portfolioXLabels(Period.D7, PortfolioGrowthGrouping.DAILY, single))
        .containsExactly("Mar 5");

    assertThat(
            PortfolioChartLabels.portfolioXLabels(Period.D30, PortfolioGrowthGrouping.DAILY, null))
        .isEmpty();
    assertThat(
            PortfolioChartLabels.portfolioXLabels(
                Period.D30, PortfolioGrowthGrouping.DAILY, List.of()))
        .isEmpty();

    List<ChartPoint> longSeries =
        IntStream.range(0, 8)
            .mapToObj(i -> new ChartPoint(LocalDate.of(2024, 1, 1).plusDays(i * 40L), i))
            .toList();
    List<String> weekly =
        PortfolioChartLabels.portfolioXLabels(
            Period.Y1, PortfolioGrowthGrouping.WEEKLY, longSeries);
    assertThat(weekly.getFirst()).isEqualTo("Jan '24");
    assertThat(weekly.getLast()).contains("'24");
    assertThat(weekly.stream().filter(label -> !label.isEmpty()).count()).isGreaterThanOrEqualTo(2);

    List<String> dailyLong =
        PortfolioChartLabels.portfolioXLabels(Period.Y1, PortfolioGrowthGrouping.DAILY, longSeries);
    assertThat(dailyLong.getFirst()).isEqualTo("Jan '24");

    List<ChartPoint> two =
        List.of(
            new ChartPoint(LocalDate.of(2024, 4, 1), 1),
            new ChartPoint(LocalDate.of(2024, 4, 2), 2));
    assertThat(PortfolioChartLabels.portfolioXLabels(Period.D7, PortfolioGrowthGrouping.DAILY, two))
        .containsExactly("Apr 1", "Apr 2");

    List<String> d90 =
        PortfolioChartLabels.portfolioXLabels(
            Period.D90, PortfolioGrowthGrouping.MONTHLY, longSeries);
    assertThat(d90.stream().filter(label -> !label.isEmpty()).count()).isGreaterThanOrEqualTo(2);
  }
}
