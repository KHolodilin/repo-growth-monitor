package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TopRepositoriesSvgRenderer implements SvgBadgeRenderer {
  private static final int COLUMNS = 2;
  private static final int CELL_W = 340;
  private static final int DESC_CHARS_PER_LINE = 48;
  private static final int DESC_MAX_LINES = 2;
  private static final int DESC_LINE_HEIGHT = 14;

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
    int descBlockH = top.showDescription() ? DESC_MAX_LINES * DESC_LINE_HEIGHT + 4 : 0;
    int cellH = (top.showDescription() ? 96 : 78) + descBlockH;
    int rows = Math.max(1, (int) Math.ceil(top.items().size() / (double) COLUMNS));
    int width = 24 + COLUMNS * CELL_W;
    int height = 56 + rows * cellH;
    StringBuilder body = new StringBuilder();
    body.append(
            "<text x=\"20\" y=\"28\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"16\" font-weight=\"600\" fill=\"")
        .append(colors.title())
        .append("\">")
        .append(SvgEscape.text(top.title()))
        .append("</text>");
    body.append(
            "<text x=\"20\" y=\"46\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
        .append(colors.muted())
        .append("\">")
        .append(SvgEscape.text(top.periodWire()))
        .append("</text>");
    for (int i = 0; i < top.items().size(); i++) {
      TopRepoItem item = top.items().get(i);
      int col = i % COLUMNS;
      int row = i / COLUMNS;
      int x = 20 + col * CELL_W;
      int y = 58 + row * cellH;
      if (i > 0) {
        body.append("<line x1=\"")
            .append(x)
            .append("\" y1=\"")
            .append(y - 8)
            .append("\" x2=\"")
            .append(x + CELL_W - 20)
            .append("\" y2=\"")
            .append(y - 8)
            .append("\" stroke=\"")
            .append(colors.border())
            .append("\"/>");
      }
      String githubUrl =
          "https://github.com/"
              + SvgEscape.attr(top.ownerLogin())
              + "/"
              + SvgEscape.attr(item.name());
      body.append("<a href=\"")
          .append(githubUrl)
          .append("\" xlink:href=\"")
          .append(githubUrl)
          .append("\">");
      body.append("<text x=\"")
          .append(x)
          .append("\" y=\"")
          .append(y + 14)
          .append(
              "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"14\" font-weight=\"600\" fill=\"")
          .append(colors.title())
          .append("\">")
          .append(SvgEscape.text(item.name()))
          .append("</text>");
      body.append("</a>");
      int textY = y + 34;
      if (top.showDescription() && item.description() != null && !item.description().isBlank()) {
        List<String> lines =
            SvgTextWrap.wrap(item.description(), DESC_CHARS_PER_LINE, DESC_MAX_LINES);
        for (String line : lines) {
          body.append("<text x=\"")
              .append(x)
              .append("\" y=\"")
              .append(textY)
              .append(
                  "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"11\" fill=\"")
              .append(colors.muted())
              .append("\">")
              .append(SvgEscape.text(line))
              .append("</text>");
          textY += DESC_LINE_HEIGHT;
        }
        if (!lines.isEmpty()) {
          textY += 4;
        }
      }
      if (top.showLanguage() && item.language() != null && !item.language().isBlank()) {
        body.append("<circle cx=\"")
            .append(x + 5)
            .append("\" cy=\"")
            .append(textY - 3)
            .append("\" r=\"4\" fill=\"")
            .append(SvgEscape.attr(item.languageColor()))
            .append("\"/>");
        body.append("<text x=\"")
            .append(x + 14)
            .append("\" y=\"")
            .append(textY)
            .append(
                "\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"11\" fill=\"")
            .append(colors.muted())
            .append("\">")
            .append(SvgEscape.text(item.language()))
            .append("</text>");
      }
      String metrics =
          "★ " + NumberFormat.format(item.stars()) + "  ⑂ " + NumberFormat.format(item.forks());
      if (item.selectedMetricValue() != null) {
        metrics +=
            "  "
                + item.selectedMetricLabel()
                + " "
                + NumberFormat.format(item.selectedMetricValue());
      }
      body.append("<text x=\"")
          .append(x)
          .append("\" y=\"")
          .append(y + cellH - 18)
          .append("\" font-family=\"Segoe UI,Helvetica,Arial,sans-serif\" font-size=\"12\" fill=\"")
          .append(colors.value())
          .append("\">")
          .append(SvgEscape.text(metrics))
          .append("</text>");
      if (top.showMiniCharts() && !item.sparkline().isEmpty()) {
        body.append("<path d=\"")
            .append(SparklinePath.path(item.sparkline(), 90, 20))
            .append("\" fill=\"none\" stroke=\"")
            .append(colors.accent())
            .append("\" stroke-width=\"1.5\" transform=\"translate(")
            .append(x + CELL_W - 120)
            .append(",")
            .append(y + cellH - 36)
            .append(")\"/>");
      }
    }
    return "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\""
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
        + "\"/>"
        + body
        + "</svg>";
  }
}
