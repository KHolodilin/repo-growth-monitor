package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import org.springframework.stereotype.Component;

@Component
public class StatisticsCardSvgRenderer {
  private static final int WIDTH = 360;
  private static final int RX = 10;
  private static final int PAD = 16;
  private static final int FOOTER = 28;
  private static final String FONT = "Segoe UI,Helvetica,Arial,sans-serif";

  public String render(BadgeRenderModel model) {
    if (!(model instanceof StatisticsCardModel card)) {
      throw new IllegalArgumentException("StatisticsCardModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(card.theme());
    int rows = Math.max(1, card.metrics().size());
    int headerLines = card.showOwner() && card.badgeType() == BadgeType.REPOSITORY ? 72 : 56;
    int height = headerLines + rows * 40 + FOOTER;
    StringBuilder svg = new StringBuilder();
    svg.append(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"")
        .append(WIDTH)
        .append("\" height=\"")
        .append(height)
        .append("\" viewBox=\"0 0 ")
        .append(WIDTH)
        .append(' ')
        .append(height)
        .append("\">");
    svg.append("<rect width=\"100%\" height=\"100%\" rx=\"")
        .append(RX)
        .append("\" fill=\"")
        .append(colors.background())
        .append("\" stroke=\"")
        .append(colors.border())
        .append("\"/>");
    svg.append(GitHubMarkSvg.mark(colors.githubMark(), WIDTH - 32, 12, 16));
    svg.append(
            "<text x=\"16\" y=\"28\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"15\" font-weight=\"600\" fill=\"")
        .append(colors.title())
        .append("\">")
        .append(SvgEscape.text(card.title()))
        .append("</text>");
    int metaY = 48;
    if (card.showOwner()
        && card.badgeType() == BadgeType.REPOSITORY
        && !card.ownerLogin().isBlank()) {
      svg.append(
              "<text x=\"16\" y=\""
                  + metaY
                  + "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
          .append(colors.muted())
          .append("\">")
          .append(SvgEscape.text(card.ownerLogin()))
          .append("</text>");
      metaY += 18;
    }
    svg.append(
            "<text x=\"16\" y=\""
                + metaY
                + "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
        .append(colors.muted())
        .append("\">")
        .append(SvgEscape.text(card.subtitle()));
    if (card.periodWire() != null && !card.periodWire().isBlank()) {
      svg.append(" · ")
          .append(SvgEscape.text(BadgeRenderModelFactory.periodLabelFromWire(card.periodWire())));
    }
    svg.append("</text>");

    int y = headerLines;
    for (MetricLine line : card.metrics()) {
      svg.append(MetricIconPaths.icon(line.metric(), colors.barGreen(), 16, y - 2));
      svg.append("<text x=\"40\" y=\"")
          .append(y + 10)
          .append("\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
          .append(colors.muted())
          .append("\">")
          .append(SvgEscape.text(line.label()));
      if (line.showPeriod() && line.periodWire() != null) {
        svg.append(" · ").append(SvgEscape.text(line.periodWire()));
      }
      svg.append("</text>");
      String valueText =
          line.valueMissing() || line.value() == null
              ? "—"
              : NumberFormat.formatExact(line.value());
      svg.append("<text x=\"220\" y=\"")
          .append(y + 10)
          .append(
              "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"13\" font-weight=\"600\" fill=\"")
          .append(colors.value())
          .append("\">")
          .append(SvgEscape.text(valueText))
          .append("</text>");
      if (card.showChange() && line.change() != null) {
        svg.append("<text x=\"290\" y=\"")
            .append(y + 10)
            .append(
                "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"11\" fill=\"")
            .append(colors.muted())
            .append("\">")
            .append(SvgEscape.text(NumberFormat.formatChange(line.change())))
            .append("</text>");
      }
      if (card.showMiniCharts() && !line.sparkline().isEmpty()) {
        String path = SparklinePath.path(line.sparkline(), 56, 20);
        svg.append("<path d=\"")
            .append(path)
            .append("\" fill=\"none\" stroke=\"")
            .append(colors.barGreen())
            .append("\" stroke-width=\"1.5\" transform=\"translate(288,")
            .append(y - 2)
            .append(")\"/>");
      }
      y += 40;
    }
    int footerY = height - 12;
    svg.append(
        BadgeBrandLinks.footerLink(card.brandHref(), WIDTH - PAD, footerY, colors.muted(), FONT));
    svg.append("</svg>");
    return svg.toString();
  }
}
