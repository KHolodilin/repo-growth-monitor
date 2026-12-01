package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.ViewCounterModel;
import com.kholodilin.repogrowth.badges.service.BadgeTestSupport;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class SvgRenderersTest {
  @Test
  void renderersEscapeAndStayScriptFree() {
    StatisticsCardSvgRenderer cards = new StatisticsCardSvgRenderer();
    CompactBadgeSvgRenderer compact = new CompactBadgeSvgRenderer();
    ProfileBadgeSvgRenderer profile = new ProfileBadgeSvgRenderer(cards, compact);
    RepositoryBadgeSvgRenderer repository = new RepositoryBadgeSvgRenderer(cards, compact);
    PortfolioGrowthSvgRenderer portfolio = new PortfolioGrowthSvgRenderer();
    TopRepositoriesSvgRenderer top = new TopRepositoriesSvgRenderer();
    ViewCounterSvgRenderer views = new ViewCounterSvgRenderer();
    SvgBadgeRendererRegistry registry =
        new SvgBadgeRendererRegistry(List.of(profile, repository, portfolio, top, views));

    String card =
        registry.render(
            BadgeType.PROFILE,
            new StatisticsCardModel(
                BadgeType.PROFILE,
                BadgeTheme.LIGHT,
                "Profile statistics",
                "owner<script>",
                "30d",
                true,
                true,
                true,
                "owner<script>",
                "Dec 1, 2026",
                "http://localhost:8082/owner<script>",
                List.of(
                    MetricLine.withSparkline(
                        BadgeMetric.STARS,
                        10L,
                        2L,
                        false,
                        "30d",
                        List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 8))))));
    assertThat(card)
        .contains("&lt;script&gt;")
        .doesNotContain("<script>")
        .contains("width=\"360\"");

    String compactSvg =
        registry.render(
            BadgeType.REPOSITORY,
            new CompactBadgeModel(
                BadgeType.REPOSITORY,
                BadgeTheme.DARK,
                "7d",
                true,
                "owner",
                List.of(MetricLine.of(BadgeMetric.VIEWS, null, null, true, "7d"))));
    assertThat(compactSvg).contains("—").contains("width=\"360\"");

    assertThat(
            registry.render(
                BadgeType.PORTFOLIO_GROWTH,
                new PortfolioGrowthModel(
                    BadgeTheme.LIGHT,
                    "Portfolio star growth",
                    "30d",
                    "Last 30 days",
                    "owner",
                    true,
                    "http://localhost:8082/owner",
                    100L,
                    5L,
                    PortfolioGrowthConfig.Mode.TOTAL_STARS,
                    List.of(new ChartPoint(LocalDate.of(2024, 1, 1), 100)),
                    List.of("1 Jan"))))
        .contains("Portfolio star growth")
        .contains("width=\"360\"");

    String topSvg =
        registry.render(
            BadgeType.TOP_REPOSITORIES,
            BadgeTestSupport.topModel(
                BadgeTheme.LIGHT,
                "Top repositories",
                "30d",
                "acme",
                false,
                false,
                false,
                List.of(
                    new TopRepoItem(
                        1L, "demo", "desc", "Java", "#b07219", 10, 2, 10L, "Stars", List.of()))));
    assertThat(topSvg)
        .contains("width=\"360\"")
        .contains("Top repositories")
        .contains("demo")
        .contains("href=\"http://localhost:8082/acme/demo?tab=stats\"")
        .contains("fill=\"#0969da\"")
        .contains("fill=\"#3fb950\"")
        .doesNotContain("desc");

    assertThat(
            registry.render(
                BadgeType.VIEW_COUNTER, new ViewCounterModel(BadgeTheme.LIGHT, "Profile views", 9)))
        .contains("9");
  }
}
