package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import com.kholodilin.repogrowth.badges.util.render.BadgeBrandLinks;
import com.kholodilin.repogrowth.badges.util.render.BadgeFooterTexts;
import com.kholodilin.repogrowth.badges.util.render.BadgeSvgDividers;
import com.kholodilin.repogrowth.badges.util.render.BadgeSvgPrimitives;
import com.kholodilin.repogrowth.badges.util.render.StatisticsCardLayout;
import com.kholodilin.repogrowth.badges.util.render.StatisticsCardRows;
import org.springframework.stereotype.Service;

/**
 * Profile / Repository Statistics card SVG. Normative layout: Valera Repository statistics light /
 * dark 4-variant mocks (Show change × Mini charts).
 */
@Service
public class StatisticsCardSvgRenderer {

  public String render(BadgeRenderModel model) {
    if (!(model instanceof StatisticsCardModel card)) {
      throw new IllegalArgumentException("StatisticsCardModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(card.theme());
    StatisticsCardLayout.Positions layout = StatisticsCardLayout.measure(card);

    StringBuilder svg = new StringBuilder();
    svg.append(
        BadgeSvgPrimitives.openCard(
            StatisticsCardLayout.WIDTH,
            layout.height(),
            StatisticsCardLayout.RX,
            colors.background(),
            colors.border()));
    appendHeader(svg, card, colors, layout);
    svg.append(BadgeSvgDividers.edge(layout.headerDividerY(), colors, StatisticsCardLayout.WIDTH));
    StatisticsCardRows.append(svg, card, colors, layout);
    appendFooter(svg, card, colors, layout);
    svg.append("</svg>");
    return svg.toString();
  }

  private static void appendHeader(
      StringBuilder svg,
      StatisticsCardModel card,
      BadgeThemeColors colors,
      StatisticsCardLayout.Positions layout) {
    svg.append(
        BadgeSvgPrimitives.text(
            StatisticsCardLayout.PAD, layout.headerY(), 16, "700", colors.title(), card.title()));
    if (layout.hasOwner()) {
      svg.append(
          BadgeSvgPrimitives.text(
              StatisticsCardLayout.PAD,
              layout.ownerY(),
              12,
              null,
              colors.muted(),
              card.ownerLogin()));
    }
    if (layout.hasRepo()) {
      svg.append(
          linkedText(
              card.brandHref(),
              StatisticsCardLayout.PAD,
              layout.repoY(),
              13,
              "600",
              colors.accent(),
              layout.repoText()));
    }
  }

  private static void appendFooter(
      StringBuilder svg,
      StatisticsCardModel card,
      BadgeThemeColors colors,
      StatisticsCardLayout.Positions layout) {
    int footerDividerY = layout.height() - StatisticsCardLayout.FOOTER;
    svg.append(BadgeSvgDividers.edge(footerDividerY, colors, StatisticsCardLayout.WIDTH));
    int footerY = layout.height() - 12;
    String footerLeft = BadgeFooterTexts.left(layout.periodLabel(), card.dataDate());
    if (!footerLeft.isEmpty()) {
      svg.append(
          BadgeSvgPrimitives.text(
              StatisticsCardLayout.PAD, footerY, 11, null, colors.muted(), footerLeft));
    }
    svg.append(
        BadgeBrandLinks.footerLink(
            card.brandHref(),
            StatisticsCardLayout.WIDTH - StatisticsCardLayout.PAD,
            footerY,
            colors.accent(),
            BadgeSvgPrimitives.FONT));
  }

  private static String linkedText(
      String href, int x, int y, int size, String weight, String fill, String content) {
    String safeHref = SvgEscape.attr(href == null ? "" : href);
    return "<a href=\""
        + safeHref
        + "\" xlink:href=\""
        + safeHref
        + "\" target=\"_blank\" rel=\"noopener noreferrer\">"
        + BadgeSvgPrimitives.text(x, y, size, weight, fill, content)
        + "</a>";
  }
}
