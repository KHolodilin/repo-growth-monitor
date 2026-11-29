package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import org.springframework.stereotype.Component;

@Component
public class CompactBadgeSvgRenderer {
  public String render(BadgeRenderModel model) {
    if (!(model instanceof CompactBadgeModel compact)) {
      throw new IllegalArgumentException("CompactBadgeModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(compact.theme());
    StringBuilder body = new StringBuilder();
    int x = 14;
    for (int i = 0; i < compact.metrics().size(); i++) {
      MetricLine line = compact.metrics().get(i);
      if (i > 0) {
        body.append("<text x=\"")
            .append(x)
            .append(
                "\" y=\"20\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
            .append(colors.muted())
            .append("\">|</text>");
        x += 12;
      }
      body.append(MetricIconPaths.icon(line.metric(), colors.accent(), x, 6));
      x += 20;
      String label = line.label();
      if (line.showPeriod() && line.periodWire() != null) {
        label = label + " · " + line.periodWire();
      }
      String value =
          line.valueMissing() || line.value() == null ? "—" : NumberFormat.format(line.value());
      String text = label + " " + value;
      body.append("<text x=\"")
          .append(x)
          .append(
              "\" y=\"20\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
          .append(colors.value())
          .append("\">")
          .append(SvgEscape.text(text))
          .append("</text>");
      x += Math.max(70, text.length() * 7);
    }
    int width = Math.max(120, x + 10);
    return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\""
        + width
        + "\" height=\"32\" viewBox=\"0 0 "
        + width
        + " 32\"><rect width=\"100%\" height=\"100%\" rx=\"6\" fill=\""
        + colors.background()
        + "\" stroke=\""
        + colors.border()
        + "\"/>"
        + body
        + "</svg>";
  }
}
