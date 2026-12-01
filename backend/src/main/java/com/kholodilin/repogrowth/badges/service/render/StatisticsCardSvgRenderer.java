package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class StatisticsCardSvgRenderer {
  private static final int WIDTH = 360;
  private static final int RX = 10;
  private static final int PAD = 16;
  private static final int FOOTER = 28;
  private static final int ROW = 40;
  private static final int TITLE_CHARS = 34;
  private static final int DIVIDER_STROKE = 1;
  private static final String DIVIDER_STROKE_EDGE_DARK = "#ffffff";
  private static final String DIVIDER_STROKE_EDGE_LIGHT = "#000000";
  private static final String FONT = "Segoe UI,Helvetica,Arial,sans-serif";

  public String render(BadgeRenderModel model) {
    if (!(model instanceof StatisticsCardModel card)) {
      throw new IllegalArgumentException("StatisticsCardModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(card.theme());
    List<String> titleLines = SvgTextWrap.wrap(card.title(), TITLE_CHARS, 2);
    if (titleLines.isEmpty()) {
      titleLines = List.of("");
    }
    int rows = Math.max(1, card.metrics().size());
    // Title lines + subtitle + header/body divider gap, then rows, then body/footer divider +
    // footer.
    int headerBlock = 28 + (titleLines.size() - 1) * 18 + 20 + 14;
    int height = headerBlock + rows * ROW + 14 + FOOTER;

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
    // Keep card stroke inside viewBox (same inset pattern as Top).
    svg.append("<rect x=\"0.5\" y=\"0.5\" width=\"")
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
    svg.append(GitHubMarkSvg.mark(colors.githubMark(), WIDTH - 32, 12, 16));

    int titleY = 28;
    for (String line : titleLines) {
      svg.append("<text x=\"")
          .append(PAD)
          .append("\" y=\"")
          .append(titleY)
          .append("\" font-family=\"")
          .append(FONT)
          .append("\" font-size=\"15\" font-weight=\"600\" fill=\"")
          .append(colors.title())
          .append("\">")
          .append(SvgEscape.text(line))
          .append("</text>");
      titleY += 18;
    }

    // Owner is already in owner/repo titles — do not repeat a muted owner line.
    int metaY = titleY + 2;
    svg.append("<text x=\"")
        .append(PAD)
        .append("\" y=\"")
        .append(metaY)
        .append("\" font-family=\"")
        .append(FONT)
        .append("\" font-size=\"12\" fill=\"")
        .append(colors.muted())
        .append("\">")
        .append(SvgEscape.text(card.subtitle()));
    if (card.periodWire() != null && !card.periodWire().isBlank()) {
      svg.append(" · ")
          .append(SvgEscape.text(BadgeRenderModelFactory.periodLabelFromWire(card.periodWire())));
    }
    svg.append("</text>");

    int dividerY = metaY + 12;
    svg.append(divider(dividerY, edgeDividerStroke(colors)));

    int y = dividerY + 16;
    for (MetricLine line : card.metrics()) {
      svg.append(MetricIconPaths.icon(line.metric(), colors.barGreen(), 16, y - 2));
      svg.append("<text x=\"40\" y=\"")
          .append(y + 10)
          .append("\" font-family=\"")
          .append(FONT)
          .append("\" font-size=\"12\" fill=\"")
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
          .append("\" font-family=\"")
          .append(FONT)
          .append("\" font-size=\"13\" font-weight=\"600\" fill=\"")
          .append(colors.value())
          .append("\">")
          .append(SvgEscape.text(valueText))
          .append("</text>");
      if (card.showChange() && line.change() != null) {
        svg.append("<text x=\"290\" y=\"")
            .append(y + 10)
            .append("\" font-family=\"")
            .append(FONT)
            .append("\" font-size=\"11\" fill=\"")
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
      y += ROW;
    }

    int footerDividerY = height - FOOTER;
    svg.append(divider(footerDividerY, edgeDividerStroke(colors)));
    int footerY = height - 12;
    svg.append(
        BadgeBrandLinks.footerLink(card.brandHref(), WIDTH - PAD, footerY, colors.muted(), FONT));
    svg.append("</svg>");
    return svg.toString();
  }

  private static String edgeDividerStroke(BadgeThemeColors colors) {
    return colors.background().equalsIgnoreCase("#0d1117")
        ? DIVIDER_STROKE_EDGE_DARK
        : DIVIDER_STROKE_EDGE_LIGHT;
  }

  private static String divider(int y, String stroke) {
    return "<line x1=\""
        + PAD
        + "\" y1=\""
        + y
        + "\" x2=\""
        + (WIDTH - PAD)
        + "\" y2=\""
        + y
        + "\" stroke=\""
        + stroke
        + "\" stroke-width=\""
        + DIVIDER_STROKE
        + "\"/>";
  }
}
