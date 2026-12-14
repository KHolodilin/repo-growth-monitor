package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeMetricsSnapshot;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.model.config.ViewCounterConfig;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesData;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesModel;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthGrouping;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.service.export.EmbedCodeExporter;
import com.kholodilin.repogrowth.badges.util.render.BadgeBrandLinks;
import com.kholodilin.repogrowth.badges.util.render.BadgePeriodLabels;
import com.kholodilin.repogrowth.badges.util.render.PortfolioChartLabels;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
public class BadgeRenderModelFactory {
  private static final DateTimeFormatter DATA_DAY =
      DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);

  private final Clock clock;
  private final EmbedCodeExporter embeds;

  public BadgeRenderModel from(BadgeMetricsSnapshot snapshot) {
    return switch (snapshot.config()) {
      case ProfileBadgeConfig config ->
          profileOrRepo(
              snapshot,
              config.format(),
              config.showChange(),
              config.showMiniCharts(),
              config.showOwner(),
              true);
      case RepositoryBadgeConfig config ->
          profileOrRepo(
              snapshot,
              config.format(),
              config.showChange(),
              config.showMiniCharts(),
              config.showOwner(),
              false);
      case PortfolioGrowthConfig config -> portfolio(snapshot, config);
      case TopRepositoriesConfig config -> top(snapshot, config);
      case MostUsedLanguagesConfig config -> languages(snapshot, config);
      case ViewCounterConfig config ->
          new ViewCounterModel(snapshot.theme(), config.label(), snapshot.profileViews());
    };
  }

  private BadgeRenderModel profileOrRepo(
      BadgeMetricsSnapshot snapshot,
      BadgeFormat format,
      boolean showChange,
      boolean showMiniCharts,
      boolean showOwner,
      boolean profile) {
    String periodWire = BadgePeriods.wire(snapshot.period());
    List<MetricLine> lines = metricLines(snapshot, showMiniCharts, periodWire);
    String ownerLogin = nullToEmpty(snapshot.ownerLogin());
    if (format == BadgeFormat.COMPACT) {
      return new CompactBadgeModel(
          snapshot.badgeType(), snapshot.theme(), periodWire, showOwner, ownerLogin, lines);
    }
    String title = profile ? "Profile statistics" : "Repository statistics";
    String repositoryName = profile ? "" : nullToEmpty(snapshot.repositoryName());
    String brandHref =
        profile
            ? BadgeBrandLinks.ownerPage(embeds.baseUrl(), ownerLogin)
            : BadgeBrandLinks.repositoryPage(embeds.baseUrl(), ownerLogin, repositoryName);
    String dataDate = LocalDate.now(clock.withZone(ZoneOffset.UTC)).format(DATA_DAY);
    return new StatisticsCardModel(
        snapshot.badgeType(),
        snapshot.theme(),
        title,
        repositoryName,
        periodWire,
        showChange,
        showMiniCharts,
        showOwner,
        ownerLogin,
        dataDate,
        brandHref,
        lines);
  }

  private List<MetricLine> metricLines(
      BadgeMetricsSnapshot snapshot, boolean miniCharts, String periodWire) {
    List<BadgeMetric> requested =
        switch (snapshot.config()) {
          case ProfileBadgeConfig c -> {
            List<BadgeMetric> metrics = new ArrayList<>(c.metrics());
            if (c.includeProfileViews() && !metrics.contains(BadgeMetric.PROFILE_VIEWS)) {
              metrics.add(BadgeMetric.PROFILE_VIEWS);
            }
            yield metrics;
          }
          case RepositoryBadgeConfig c -> c.metrics();
          default -> List.of();
        };
    List<MetricLine> lines = new ArrayList<>();
    for (BadgeMetric metric : requested) {
      BadgeMetricsSnapshot.MetricValue value =
          snapshot.metrics().getOrDefault(metric, BadgeMetricsSnapshot.MetricValue.absent());
      boolean showPeriod = metric.isTraffic() || metric == BadgeMetric.STARS_GAINED;
      List<ChartPoint> spark =
          miniCharts ? snapshot.sparklines().getOrDefault(metric, List.of()) : List.of();
      lines.add(
          MetricLine.withSparkline(
              metric,
              value.value(),
              value.change(),
              value.changePercent(),
              showPeriod,
              periodWire,
              spark));
    }
    return lines;
  }

  private PortfolioGrowthModel portfolio(
      BadgeMetricsSnapshot snapshot, PortfolioGrowthConfig config) {
    boolean gains = config.mode() == PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY;
    PortfolioGrowthGrouping grouping =
        gains
            ? PortfolioGrowthGrouping.forGains(snapshot.period())
            : PortfolioGrowthGrouping.forTotal(snapshot.period());
    BadgeMetric metric = config.metric() == null ? BadgeMetric.STARS : config.metric();
    String title = portfolioTitle(metric, grouping, config.mode());
    List<ChartPoint> points = snapshot.portfolioPoints();
    List<String> labels = portfolioXLabels(snapshot.period(), grouping, points);
    String ownerLogin = nullToEmpty(snapshot.ownerLogin());
    String dataDate = LocalDate.now(clock.withZone(ZoneOffset.UTC)).format(DATA_DAY);
    String plotCaption = gains ? grouping.label() + " change." : "";
    return new PortfolioGrowthModel(
        snapshot.theme(),
        title,
        BadgePeriods.wire(snapshot.period()),
        periodLabel(snapshot.period()),
        portfolioRangeLabel(snapshot.period(), points),
        ownerLogin,
        config.showOwner(),
        BadgeBrandLinks.ownerPage(embeds.baseUrl(), ownerLogin),
        dataDate,
        snapshot.portfolioTotal(),
        snapshot.portfolioGained(),
        metric,
        config.mode(),
        grouping,
        plotCaption,
        points,
        labels,
        portfolioYLabels(points, gains));
  }

  static String portfolioTitle(
      BadgeMetric metric, PortfolioGrowthGrouping grouping, PortfolioGrowthConfig.Mode mode) {
    BadgeMetric effective = metric == null ? BadgeMetric.STARS : metric;
    boolean gains = mode == PortfolioGrowthConfig.Mode.STARS_GAINED_PER_DAY;
    if (effective == BadgeMetric.STARS) {
      return gains ? grouping.label() + " star gains" : "Portfolio star growth";
    }
    String label = effective.label().toLowerCase(Locale.ROOT);
    return gains ? "Portfolio " + label + " gained" : "Portfolio " + label + " growth";
  }

  static String portfolioTitle(PortfolioGrowthGrouping grouping, PortfolioGrowthConfig.Mode mode) {
    return portfolioTitle(BadgeMetric.STARS, grouping, mode);
  }

  /** Legacy helper kept for older tests that pass a metric. */
  static String portfolioTitle(BadgeMetric metric, PortfolioGrowthConfig.Mode mode) {
    return portfolioTitle(metric, PortfolioGrowthGrouping.DAILY, mode);
  }

  private MostUsedLanguagesModel languages(
      BadgeMetricsSnapshot snapshot, MostUsedLanguagesConfig config) {
    MostUsedLanguagesData data = snapshot.languages();
    String ownerLogin = nullToEmpty(snapshot.ownerLogin());
    String dataDate =
        data.oldestObservedAt() == null
            ? ""
            : data.oldestObservedAt().atZone(ZoneOffset.UTC).format(DATA_DAY);
    return new MostUsedLanguagesModel(
        snapshot.theme(),
        MostUsedLanguagesModel.TITLE,
        ownerLogin,
        config.showOwner(),
        BadgeBrandLinks.ownerPage(embeds.baseUrl(), ownerLogin),
        dataDate,
        data.languages(),
        data.other(),
        data.coveredRepositories(),
        data.eligibleRepositories(),
        data.status(),
        data.stale());
  }

  private TopRepositoriesModel top(BadgeMetricsSnapshot snapshot, TopRepositoriesConfig config) {
    String periodWire = BadgePeriods.wire(snapshot.period());
    String periodLabel = periodLabelForTop(config.rankBy(), snapshot.period());
    String title = topTitle(config.rankBy());
    boolean manual = config.selectionMode() == TopRepositoriesConfig.SelectionMode.MANUAL;
    Long portfolioTotal = resolveTopPortfolioTotal(snapshot, config);
    String dataDate = LocalDate.now(clock.withZone(ZoneOffset.UTC)).format(DATA_DAY);
    String ownerLogin = nullToEmpty(snapshot.ownerLogin());
    return new TopRepositoriesModel(
        snapshot.theme(),
        title,
        periodWire,
        periodLabel,
        ownerLogin,
        config.showOwner(),
        config.showPortfolioTotal(),
        config.showComparisonBars(),
        manual,
        config.rankBy().label(),
        portfolioTotal,
        Math.max(snapshot.topScopeCount(), snapshot.topRepositories().size()),
        dataDate,
        BadgeBrandLinks.ownerPage(embeds.baseUrl(), ownerLogin),
        config.showDescription(),
        config.showLanguage(),
        config.showMiniCharts(),
        snapshot.topRepositories());
  }

  private static Long resolveTopPortfolioTotal(
      BadgeMetricsSnapshot snapshot, TopRepositoriesConfig config) {
    if (config.rankBy() == BadgeMetric.STARS) {
      long sum = 0;
      for (TopRepoItem item : snapshot.topRepositories()) {
        sum += item.stars();
      }
      return sum > 0 ? sum : null;
    }
    long sum = 0;
    boolean any = false;
    for (TopRepoItem item : snapshot.topRepositories()) {
      if (item.selectedMetricValue() != null) {
        sum += item.selectedMetricValue();
        any = true;
      }
    }
    return any ? sum : null;
  }

  static String topTitle(BadgeMetric rankBy) {
    return switch (rankBy) {
      case STARS -> "Top repositories";
      case VISITORS -> "Repository visitors";
      default -> "Top repositories by " + rankBy.label();
    };
  }

  static String periodLabel(Period period) {
    return BadgePeriodLabels.periodLabel(period);
  }

  public static String periodLabelFromWire(String wire) {
    return BadgePeriodLabels.periodLabelFromWire(wire);
  }

  static String portfolioRangeLabel(Period period, List<ChartPoint> points) {
    if (period != Period.ALL && period != Period.Y1) {
      return "";
    }
    if (points == null || points.isEmpty()) {
      return "";
    }
    DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    LocalDate first = points.getFirst().date();
    LocalDate last = points.getLast().date();
    if (first.getYear() == last.getYear() && first.getMonth() == last.getMonth()) {
      return first.format(fmt);
    }
    return first.format(fmt) + " – " + last.format(fmt);
  }

  static List<String> portfolioYLabels(List<ChartPoint> points, boolean gains) {
    return PortfolioChartLabels.yLabels(points, gains);
  }

  static List<String> portfolioXLabels(
      Period period, PortfolioGrowthGrouping grouping, List<ChartPoint> points) {
    return PortfolioChartLabels.portfolioXLabels(period, grouping, points);
  }

  private static String periodLabelForTop(BadgeMetric rankBy, Period period) {
    if (rankBy == BadgeMetric.STARS) {
      return "";
    }
    return periodLabel(period);
  }

  static List<String> xLabels(Period period, List<ChartPoint> points) {
    return PortfolioChartLabels.xLabels(period, points);
  }

  private static String nullToEmpty(String value) {
    return value == null ? "" : value;
  }
}
