package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.CompactBadgeModel;
import com.kholodilin.repogrowth.badges.model.render.MetricLine;
import com.kholodilin.repogrowth.badges.util.render.GitHubMarkSvg;
import com.kholodilin.repogrowth.badges.util.render.MetricIconPaths;
import org.springframework.stereotype.Service;

@Service
public class CompactBadgeSvgRenderer {
  private static final int WIDTH = 360;
  private static final int HEIGHT = 32;

  public String render(BadgeRenderModel model) {
    if (!(model instanceof CompactBadgeModel compact)) {
      throw new IllegalArgumentException("CompactBadgeModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(compact.theme());
    StringBuilder body = new StringBuilder();
    body.append(GitHubMarkSvg.mark(colors.githubMark(), 10, 8, 14));
    int x = 30;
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
      body.append(MetricIconPaths.icon(line.metric(), colors.barGreen(), x, 8, 14));
      x += 18;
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
    return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\""
        + WIDTH
        + "\" height=\""
        + HEIGHT
        + "\" viewBox=\"0 0 "
        + WIDTH
        + " "
        + HEIGHT
        + "\"><rect width=\"100%\" height=\"100%\" rx=\"6\" fill=\""
        + colors.background()
        + "\" stroke=\""
        + colors.border()
        + "\"/>"
        + body
        + "</svg>";
  }
}
