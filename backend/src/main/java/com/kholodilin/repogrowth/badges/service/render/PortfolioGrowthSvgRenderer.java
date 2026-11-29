package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.PortfolioGrowthModel;
import org.springframework.stereotype.Component;

@Component
public class PortfolioGrowthSvgRenderer implements SvgBadgeRenderer {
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
    int width = 720;
    int height = 220;
    String path = SparklinePath.path(chart.points(), 660, 120);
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
        double x = n == 1 ? 30 : 30 + 660.0 * i / (n - 1.0);
        labels
            .append("<text x=\"")
            .append(String.format(java.util.Locale.US, "%.1f", x))
            .append(
                "\" y=\"200\" text-anchor=\"middle\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"10\" fill=\"")
            .append(colors.muted())
            .append("\">")
            .append(SvgEscape.text(label))
            .append("</text>");
      }
    }
    return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\""
        + width
        + "\" height=\""
        + height
        + "\" viewBox=\"0 0 "
        + width
        + " "
        + height
        + "\"><rect width=\"100%\" height=\"100%\" rx=\"8\" fill=\""
        + colors.background()
        + "\" stroke=\""
        + colors.border()
        + "\"/><text x=\"24\" y=\"28\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"16\" font-weight=\"600\" fill=\""
        + colors.title()
        + "\">"
        + SvgEscape.text(chart.title())
        + "</text><text x=\"24\" y=\"48\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\""
        + colors.muted()
        + "\">"
        + SvgEscape.text(chart.periodWire())
        + " · total "
        + SvgEscape.text(total)
        + " · gained "
        + SvgEscape.text(gained)
        + "</text><path d=\""
        + path
        + "\" fill=\"none\" stroke=\""
        + colors.accent()
        + "\" stroke-width=\"2\" transform=\"translate(30,60)\"/>"
        + labels
        + "</svg>";
  }
}
