package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.util.render.BadgeBrandLinks;
import com.kholodilin.repogrowth.badges.util.render.BadgeFooterTexts;
import com.kholodilin.repogrowth.badges.util.render.BadgeSvgDividers;
import com.kholodilin.repogrowth.badges.util.render.TopRepositoriesRowRenderer;
import com.kholodilin.repogrowth.badges.util.render.TopRepositoriesSvgGeometry;
import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * Appendix A6 Top repositories SVG: 360px ranked list with summary, same-row comparison bars, and
 * footer. Normative Dark card: constructor-normative-top.png.
 */
@Service
public class TopRepositoriesSvgRenderer implements SvgBadgeRenderer {
  private static final int WIDTH = TopRepositoriesSvgGeometry.WIDTH;
  private static final int PAD = TopRepositoriesSvgGeometry.PAD;
  private static final int RX = TopRepositoriesSvgGeometry.RX;
  private static final int ROW_GAP = TopRepositoriesSvgGeometry.ROW_GAP;
  private static final String FONT = TopRepositoriesSvgGeometry.FONT;

  @Override
  public BadgeType type() {
    return BadgeType.TOP_REPOSITORIES;
  }

  @Override
  public String render(BadgeRenderModel model) {
    if (!(model instanceof TopRepositoriesModel top)) {
      throw new IllegalArgumentException("TopRepositoriesModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(top.theme());
    long maxValue = TopRepositoriesSvgGeometry.maxDisplayedValue(top.items());
    boolean bars = top.showComparisonBars();
    int valueCluster = TopRepositoriesSvgGeometry.valueClusterWidth(top.items());
    int nameChars = TopRepositoriesSvgGeometry.nameChars(bars, valueCluster);
    TopRepositoriesSvgGeometry.Layout layout = TopRepositoriesSvgGeometry.layout(top, nameChars);

    StringBuilder body = new StringBuilder();
    appendCard(body, layout.height(), colors);
    int y = appendTitleOwnerSummary(body, top, layout, colors);
    y = appendSection(body, top, y, colors);
    y = appendRows(body, top, y, bars, valueCluster, nameChars, maxValue, colors);
    appendFooter(body, top, y, colors);

    return "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\""
        + WIDTH
        + "\" height=\""
        + layout.height()
        + "\" viewBox=\"0 0 "
        + WIDTH
        + " "
        + layout.height()
        + "\">"
        + body
        + "</svg>";
  }

  private static void appendCard(StringBuilder body, int height, BadgeThemeColors colors) {
    body.append("<rect x=\"0.5\" y=\"0.5\" width=\"")
        .append(WIDTH - 1)
        .append("\" height=\"")
        .append(height - 1)
        .append("\" rx=\"")
        .append(RX)
        .append("\" fill=\"")
        .append(colors.background())
        .append("\" stroke=\"")
        .append(colors.border())
        .append("\"/>");
  }

  private static int appendTitleOwnerSummary(
      StringBuilder body,
      TopRepositoriesModel top,
      TopRepositoriesSvgGeometry.Layout layout,
      BadgeThemeColors colors) {
    int titleY = PAD + 18;
    for (String line : layout.titleLines()) {
      body.append(TopRepositoriesSvgGeometry.titleText(line, PAD, titleY, colors));
      titleY += 20;
    }
    int y = titleY + 2;
    if (top.showOwner() && !top.ownerLogin().isBlank()) {
      body.append(TopRepositoriesSvgGeometry.mutedText(top.ownerLogin(), PAD, y, 12, colors));
      y += 18;
    }
    if (top.showPortfolioTotal() && top.portfolioTotal() != null) {
      y = appendPortfolioTotal(body, top, y, colors);
    }
    return y;
  }

  private static int appendPortfolioTotal(
      StringBuilder body, TopRepositoriesModel top, int y, BadgeThemeColors colors) {
    y += 6;
    String totalLabel = "total " + top.rankingMetricLabel().toLowerCase(Locale.ROOT);
    body.append("<text x=\"")
        .append(PAD)
        .append("\" y=\"")
        .append(y + 22)
        .append("\" font-family=\"")
        .append(FONT)
        .append("\" font-size=\"30\" font-weight=\"600\" fill=\"")
        .append(colors.value())
        .append("\">")
        .append(SvgEscape.text(NumberFormat.format(top.portfolioTotal())))
        .append("<tspan font-size=\"14\" font-weight=\"400\" fill=\"")
        .append(colors.muted())
        .append("\"> ")
        .append(SvgEscape.text(totalLabel))
        .append("</tspan></text>");
    body.append(
        TopRepositoriesSvgGeometry.mutedText(
            "Across " + top.scopeCount() + " repositories", PAD, y + 42, 12, colors));
    return y + 52;
  }

  private static int appendSection(
      StringBuilder body, TopRepositoriesModel top, int y, BadgeThemeColors colors) {
    y += 6;
    body.append(BadgeSvgDividers.edge(y, colors, WIDTH));
    y += 16;
    String sectionLabel =
        top.manualSelection()
            ? "Selected repositories"
            : "Top "
                + top.items().size()
                + " by "
                + top.rankingMetricLabel().toLowerCase(Locale.ROOT);
    body.append(TopRepositoriesSvgGeometry.sectionText(sectionLabel, PAD, y, colors));
    return y + 8;
  }

  private static int appendRows(
      StringBuilder body,
      TopRepositoriesModel top,
      int y,
      boolean bars,
      int valueCluster,
      int nameChars,
      long maxValue,
      BadgeThemeColors colors) {
    int rank = 1;
    for (TopRepoItem item : top.items()) {
      y += ROW_GAP;
      body.append(
          BadgeSvgDividers.horizontal(
              y, colors.border(), BadgeSvgDividers.STROKE, PAD, WIDTH - PAD));
      y += ROW_GAP;
      TopRepositoriesRowRenderer.RowResult row =
          TopRepositoriesRowRenderer.render(
              top, item, rank, y, bars, valueCluster, nameChars, maxValue, colors);
      body.append(row.markup());
      y = row.nextY();
      rank++;
    }
    return y;
  }

  private static void appendFooter(
      StringBuilder body, TopRepositoriesModel top, int y, BadgeThemeColors colors) {
    y += ROW_GAP;
    body.append(BadgeSvgDividers.edge(y, colors, WIDTH));
    y += 16;
    String footerLeft = BadgeFooterTexts.left(top.periodLabel(), top.dataDate());
    if (!footerLeft.isEmpty()) {
      body.append(TopRepositoriesSvgGeometry.mutedText(footerLeft, PAD, y, 11, colors));
    }
    body.append(BadgeBrandLinks.footerLink(top.brandHref(), WIDTH - PAD, y, colors.muted(), FONT));
  }
}
