package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.model.render.StatisticsCardModel;
import org.springframework.stereotype.Component;

@Component
public class StatisticsCardSvgRenderer {
  public String render(BadgeRenderModel model) {
    if (!(model instanceof StatisticsCardModel card)) {
      throw new IllegalArgumentException("StatisticsCardModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(card.theme());
    int rows = Math.max(1, card.metrics().size());
    int width = 520;
    int height = 72 + rows * 44;
    StringBuilder svg = new StringBuilder();
    svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"")
        .append(width)
        .append("\" height=\"")
        .append(height)
        .append("\" viewBox=\"0 0 ")
        .append(width)
        .append(' ')
        .append(height)
        .append("\">");
    svg.append("<rect width=\"100%\" height=\"100%\" rx=\"8\" fill=\"")
        .append(colors.background())
        .append("\" stroke=\"")
        .append(colors.border())
        .append("\"/>");
    svg.append(
            "<text x=\"20\" y=\"28\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"16\" font-weight=\"600\" fill=\"")
        .append(colors.title())
        .append("\">")
        .append(SvgEscape.text(card.title()))
        .append("</text>");
    svg.append(
            "<text x=\"20\" y=\"48\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
        .append(colors.muted())
        .append("\">")
        .append(SvgEscape.text(card.subtitle()));
    if (card.periodWire() != null) {
      svg.append(" · ").append(SvgEscape.text(card.periodWire()));
    }
    svg.append("</text>");
    int y = 70;
    for (MetricLine line : card.metrics()) {
      svg.append(MetricIconPaths.icon(line.metric(), colors.accent(), 20, y - 4));
      svg.append("<text x=\"44\" y=\"")
          .append(y + 8)
          .append("\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"13\" fill=\"")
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
      svg.append("<text x=\"280\" y=\"")
          .append(y + 8)
          .append(
              "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"14\" font-weight=\"600\" fill=\"")
          .append(colors.value())
          .append("\">")
          .append(SvgEscape.text(valueText))
          .append("</text>");
      if (card.showChange() && line.change() != null) {
        svg.append("<text x=\"360\" y=\"")
            .append(y + 8)
            .append(
                "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
            .append(colors.muted())
            .append("\">")
            .append(SvgEscape.text(NumberFormat.formatChange(line.change())))
            .append("</text>");
      }
      if (card.showMiniCharts() && !line.sparkline().isEmpty()) {
        String path = SparklinePath.path(line.sparkline(), 100, 24);
        svg.append("<path d=\"")
            .append(path)
            .append("\" fill=\"none\" stroke=\"")
            .append(colors.accent())
            .append("\" stroke-width=\"1.5\" transform=\"translate(400,")
            .append(y - 4)
            .append(")\"/>");
      }
      y += 44;
    }
    svg.append("</svg>");
    return svg.toString();
  }
}
