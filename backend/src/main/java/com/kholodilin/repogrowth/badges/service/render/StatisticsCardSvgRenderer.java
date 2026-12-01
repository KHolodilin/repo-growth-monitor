package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Profile / Repository Statistics card SVG. Normative layout: Valera Repository statistics light /
 * dark 4-variant mocks (Show change × Mini charts).
 */
@Component
public class StatisticsCardSvgRenderer {
  private static final int WIDTH = 360;
  private static final int RX = 10;
  private static final int PAD = 16;
  private static final int FOOTER = 30;
  private static final int ROW = 40;
  private static final int COL_HEADER = 22;
  private static final int REPO_CHARS = 44;
  private static final int SPARK_W = 56;
  private static final int SPARK_H = 20;
  private static final int ICON = 16;
  private static final int CHANGE_COL = 58;
  private static final int HEADER_SEP = 2;
  private static final int ROW_SEP = 1;
  private static final String FONT = "Segoe UI,Helvetica,Arial,sans-serif";

  public String render(BadgeRenderModel model) {
    if (!(model instanceof StatisticsCardModel card)) {
      throw new IllegalArgumentException("StatisticsCardModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(card.theme());
    String ownerPeriod = ownerPeriodLine(card);
    boolean hasRepo = card.repositoryName() != null && !card.repositoryName().isBlank();
    List<String> repoLines =
        hasRepo ? SvgTextWrap.wrap(card.repositoryName(), REPO_CHARS, 1) : List.of();
    String repoText = repoLines.isEmpty() ? "" : repoLines.getFirst();

    int headerY = 26;
    int y = headerY;
    y += 18; // owner · period
    if (hasRepo) {
      y += 18;
    }
    y += 10; // gap before thick separator
    int headerDividerY = y;
    y += 8 + COL_HEADER;
    int tableTop = y;
    int rows = Math.max(1, card.metrics().size());
    int height = tableTop + rows * ROW + 8 + FOOTER;

    int right = WIDTH - PAD;
    int sparkRight = right;
    int changeRight = card.showMiniCharts() ? right - SPARK_W - 10 : right;
    int totalRight = card.showChange() ? changeRight - CHANGE_COL : changeRight;
    int metricLabelX = PAD + 22;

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

    svg.append(text(PAD, headerY, 16, "700", colors.title(), card.title()));
    svg.append(text(PAD, headerY + 18, 12, null, colors.muted(), ownerPeriod));
    if (hasRepo) {
      svg.append(
          linkedText(card.brandHref(), PAD, headerY + 36, 13, "600", colors.accent(), repoText));
    }

    svg.append(divider(headerDividerY, colors.border(), HEADER_SEP, 0, WIDTH));

    int colY = headerDividerY + 8 + 12;
    svg.append(text(PAD, colY, 11, null, colors.muted(), "Metric"));
    svg.append(endText(totalRight, colY, 11, null, colors.muted(), "Total"));
    if (card.showChange()) {
      svg.append(
          endText(changeRight, colY, 11, null, colors.muted(), changeHeader(card.periodWire())));
    }
    if (card.showMiniCharts()) {
      svg.append(endText(sparkRight, colY, 11, null, colors.muted(), "Trend"));
    }

    int rowY = tableTop;
    for (int i = 0; i < card.metrics().size(); i++) {
      MetricLine line = card.metrics().get(i);
      if (i > 0) {
        svg.append(divider(rowY, colors.border(), ROW_SEP, PAD, WIDTH - PAD));
      }
      int baseline = rowY + 24;
      svg.append(MetricIconPaths.icon(line.metric(), colors.barGreen(), PAD, rowY + 12, ICON));
      svg.append(text(metricLabelX, baseline, 13, "600", colors.value(), line.label()));

      String valueText =
          line.valueMissing() || line.value() == null
              ? "—"
              : NumberFormat.formatExact(line.value());
      svg.append(endText(totalRight, baseline, 14, "700", colors.value(), valueText));

      if (card.showChange()) {
        String changeText;
        String changeFill;
        if (line.changePercent() == null) {
          changeText = "—";
          changeFill = colors.muted();
        } else {
          changeText = NumberFormat.formatPercentChange(line.changePercent());
          changeFill = changeFill(line.changePercent(), colors);
        }
        svg.append(endText(changeRight, baseline, 13, "600", changeFill, changeText));
      }

      if (card.showMiniCharts() && !line.sparkline().isEmpty()) {
        String path = SparklinePath.path(line.sparkline(), SPARK_W, SPARK_H);
        double sparkX = sparkRight - SPARK_W;
        double sparkY = rowY + (ROW - SPARK_H) / 2.0;
        svg.append("<path d=\"")
            .append(path)
            .append("\" fill=\"none\" stroke=\"")
            .append(colors.barGreen())
            .append(
                "\" stroke-width=\"2\" stroke-linejoin=\"round\" stroke-linecap=\"round\" transform=\"translate(")
            .append(sparkX)
            .append(',')
            .append(sparkY)
            .append(")\"/>");
      }
      rowY += ROW;
    }

    int footerDividerY = height - FOOTER;
    svg.append(divider(footerDividerY, colors.border(), ROW_SEP, PAD, WIDTH - PAD));
    int footerY = height - 12;
    if (card.dataDate() != null && !card.dataDate().isBlank()) {
      svg.append(text(PAD, footerY, 11, null, colors.muted(), card.dataDate()));
    }
    svg.append(
        BadgeBrandLinks.footerLink(card.brandHref(), WIDTH - PAD, footerY, colors.accent(), FONT));
    svg.append("</svg>");
    return svg.toString();
  }

  private static String ownerPeriodLine(StatisticsCardModel card) {
    String period =
        card.periodWire() == null || card.periodWire().isBlank()
            ? ""
            : BadgeRenderModelFactory.periodLabelFromWire(card.periodWire());
    boolean owner = card.showOwner() && card.ownerLogin() != null && !card.ownerLogin().isBlank();
    if (owner && !period.isEmpty()) {
      return card.ownerLogin() + " · " + period;
    }
    if (owner) {
      return card.ownerLogin();
    }
    return period;
  }

  private static String changeHeader(String periodWire) {
    if (periodWire == null || periodWire.isBlank()) {
      return "vs prev.";
    }
    return "vs prev. " + periodWire;
  }

  private static String changeFill(Double percent, BadgeThemeColors colors) {
    if (percent == null || percent == 0.0d) {
      return colors.muted();
    }
    return percent > 0.0d ? colors.changePositive() : colors.changeNegative();
  }

  private static String text(int x, int y, int size, String weight, String fill, String content) {
    StringBuilder sb = new StringBuilder();
    sb.append("<text x=\"")
        .append(x)
        .append("\" y=\"")
        .append(y)
        .append("\" font-family=\"")
        .append(FONT)
        .append("\" font-size=\"")
        .append(size)
        .append('"');
    if (weight != null) {
      sb.append(" font-weight=\"").append(weight).append('"');
    }
    sb.append(" fill=\"")
        .append(fill)
        .append("\">")
        .append(SvgEscape.text(content == null ? "" : content))
        .append("</text>");
    return sb.toString();
  }

  private static String endText(
      int x, int y, int size, String weight, String fill, String content) {
    StringBuilder sb = new StringBuilder();
    sb.append("<text x=\"")
        .append(x)
        .append("\" y=\"")
        .append(y)
        .append("\" text-anchor=\"end\" font-family=\"")
        .append(FONT)
        .append("\" font-size=\"")
        .append(size)
        .append('"');
    if (weight != null) {
      sb.append(" font-weight=\"").append(weight).append('"');
    }
    sb.append(" fill=\"")
        .append(fill)
        .append("\">")
        .append(SvgEscape.text(content == null ? "" : content))
        .append("</text>");
    return sb.toString();
  }

  private static String linkedText(
      String href, int x, int y, int size, String weight, String fill, String content) {
    String safeHref = SvgEscape.attr(href == null ? "" : href);
    return "<a href=\""
        + safeHref
        + "\" xlink:href=\""
        + safeHref
        + "\" target=\"_blank\" rel=\"noopener noreferrer\">"
        + text(x, y, size, weight, fill, content)
        + "</a>";
  }

  private static String divider(int y, String stroke, int strokeWidth, int x1, int x2) {
    return "<line x1=\""
        + x1
        + "\" y1=\""
        + y
        + "\" x2=\""
        + x2
        + "\" y2=\""
        + y
        + "\" stroke=\""
        + stroke
        + "\" stroke-width=\""
        + strokeWidth
        + "\"/>";
  }
}
