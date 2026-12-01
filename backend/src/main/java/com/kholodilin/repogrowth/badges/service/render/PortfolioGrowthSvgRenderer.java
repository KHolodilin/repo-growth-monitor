package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import org.springframework.stereotype.Component;

@Component
public class PortfolioGrowthSvgRenderer implements SvgBadgeRenderer {
  private static final int WIDTH = 360;
  private static final int CHART_W = 300;
  private static final int CHART_H = 120;
  private static final int FOOTER = 24;
  private static final String FONT = "Segoe UI,Helvetica,Arial,sans-serif";

  @Override
  public BadgeType type() {
    return BadgeType.PORTFOLIO_GROWTH;
  }

  @Override
  public String render(BadgeRenderModel model) {
    if (!(model instanceof PortfolioGrowthModel chart)) {
      throw new IllegalArgumentException("PortfolioGrowthModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(chart.theme());
    int height = (chart.showOwner() && !chart.ownerLogin().isBlank() ? 260 : 240) + FOOTER;
    String path = SparklinePath.path(chart.points(), CHART_W, CHART_H);
    String total = chart.total() == null ? "—" : NumberFormat.formatExact(chart.total());
    String gained = chart.gained() == null ? "—" : NumberFormat.formatChange(chart.gained());
    StringBuilder labels = new StringBuilder();
    if (!chart.xLabels().isEmpty() && !chart.points().isEmpty()) {
      int n = chart.xLabels().size();
      for (int i = 0; i < n; i++) {
        String label = chart.xLabels().get(i);
        if (label == null || label.isBlank()) {
          continue;
        }
        double x = n == 1 ? 30 : 30 + CHART_W * i / (double) (n - 1);
        labels
            .append("<text x=\"")
            .append(String.format(java.util.Locale.US, "%.1f", x))
            .append(
                "\" y=\""
                    + (height - 18 - FOOTER)
                    + "\" text-anchor=\"middle\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"10\" fill=\"")
            .append(colors.muted())
            .append("\">")
            .append(SvgEscape.text(label))
            .append("</text>");
      }
    }

    String heading = chart.title();
    if (chart.showOwner() && chart.ownerLogin() != null && !chart.ownerLogin().isBlank()) {
      heading = chart.ownerLogin() + " · " + chart.title();
    }

    int headerEdgeY = 58;
    int footerEdgeY = height - FOOTER;
    return "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\""
        + WIDTH
        + "\" height=\""
        + height
        + "\" viewBox=\"0 0 "
        + WIDTH
        + " "
        + height
        + "\"><rect x=\"0.5\" y=\"0.5\" width=\""
        + (WIDTH - 1)
        + "\" height=\""
        + (height - 1)
        + "\" rx=\"10\" fill=\""
        + colors.background()
        + "\" stroke=\""
        + colors.border()
        + "\"/><text x=\"16\" y=\"28\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"15\" font-weight=\"600\" fill=\""
        + colors.title()
        + "\">"
        + SvgEscape.text(heading)
        + "</text><text x=\"16\" y=\"48\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\""
        + colors.muted()
        + "\">"
        + SvgEscape.text(chart.periodLabel())
        + " · total "
        + SvgEscape.text(total)
        + " · gained "
        + SvgEscape.text(gained)
        + "</text>"
        + BadgeSvgDividers.edge(headerEdgeY, colors, WIDTH)
        + "<path d=\""
        + path
        + "\" fill=\"none\" stroke=\""
        + colors.barGreen()
        + "\" stroke-width=\"2\" transform=\"translate(30,72)\"/>"
        + labels
        + BadgeSvgDividers.edge(footerEdgeY, colors, WIDTH)
        + BadgeBrandLinks.footerLink(
            chart.brandHref(), WIDTH - 16, height - 12, colors.muted(), FONT)
        + "</svg>";
  }
}
