package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import org.springframework.stereotype.Component;

/**
 * GitHub Pinned–like responsive HTML widget for Top repositories badges. Used for public embed
 * (iframe) and admin preview — not SVG.
 */
@Component
public class TopRepositoriesHtmlRenderer {
  private static final String STAR_ICON =
      "<svg aria-hidden=\"true\" height=\"16\" width=\"16\" viewBox=\"0 0 16 16\" fill=\"currentColor\">"
          + "<path d=\"M8 .25a.75.75 0 0 1 .673.418l1.882 3.815 4.21.612a.75.75 0 0 1 .416 1.279l-3.046"
          + " 2.97.719 4.192a.751.751 0 0 1-1.088.791L8 12.347l-3.766 1.98a.75.75 0 0 1-1.088-.79l.72-4.194"
          + "L.818 6.374a.75.75 0 0 1 .416-1.28l4.21-.611L7.327.668A.75.75 0 0 1 8 .25Z\"/></svg>";
  private static final String FORK_ICON =
      "<svg aria-hidden=\"true\" height=\"16\" width=\"16\" viewBox=\"0 0 16 16\" fill=\"currentColor\">"
          + "<path d=\"M5 5.372v.878c0 .414.336.75.75.75h4.5a.75.75 0 0 0 .75-.75v-.878a2.25 2.25 0 1 1 1.5"
          + " 0v.878a2.25 2.25 0 0 1-2.25 2.25h-1.5v2.128a2.251 2.251 0 1 1-1.5 0V8.5h-1.5A2.25 2.25 0 0 1"
          + " 3.5 6.25v-.878a2.25 2.25 0 1 1 1.5 0ZM5 1.5a.75.75 0 1 0 0 1.5.75.75 0 0 0 0-1.5Zm6.75.75a.75.75"
          + " 0 1 0 0-1.5.75.75 0 0 0 0 1.5ZM4.25 12.75a.75.75 0 1 0 1.5 0 .75.75 0 0 0-1.5 0Z\"/></svg>";

  /** Full HTML document for public iframe embeds. */
  public String renderDocument(TopRepositoriesModel model) {
    return "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">"
        + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
        + "<title>"
        + SvgEscape.text(heading(model))
        + "</title>"
        + styles(model.theme())
        + "</head><body>"
        + renderFragment(model)
        + "</body></html>";
  }

  /** Fragment (styles + markup) for admin preview injection. */
  public String renderFragment(TopRepositoriesModel model) {
    return styles(model.theme()) + markup(model);
  }

  private static String heading(TopRepositoriesModel model) {
    return model.title() + " (" + model.periodWire() + ")";
  }

  private static String styles(BadgeTheme theme) {
    BadgeThemeColors light = BadgeThemeColors.of(BadgeTheme.LIGHT);
    BadgeThemeColors dark = BadgeThemeColors.of(BadgeTheme.DARK);
    boolean auto = theme == BadgeTheme.AUTO;
    BadgeThemeColors primary = theme == BadgeTheme.DARK ? dark : light;
    StringBuilder css = new StringBuilder();
    css.append("<style>");
    css.append(
        "*,*::before,*::after{box-sizing:border-box}html,body{margin:0;padding:0;"
            + "background:transparent;font-family:-apple-system,BlinkMacSystemFont,\"Segoe UI\","
            + "Helvetica,Arial,sans-serif}");
    css.append(".rgm-top{")
        .append("--bg:")
        .append(primary.background())
        .append(";--border:")
        .append(primary.border())
        .append(";--title:")
        .append(primary.title())
        .append(";--muted:")
        .append(primary.muted())
        .append(";--value:")
        .append(primary.value())
        .append(";--accent:")
        .append(primary.accent())
        .append(";color:var(--value);}");
    if (auto) {
      css.append("@media (prefers-color-scheme: dark){.rgm-top{")
          .append("--bg:")
          .append(dark.background())
          .append(";--border:")
          .append(dark.border())
          .append(";--title:")
          .append(dark.title())
          .append(";--muted:")
          .append(dark.muted())
          .append(";--value:")
          .append(dark.value())
          .append(";--accent:")
          .append(dark.accent())
          .append(";}}");
    }
    css.append(
        ".rgm-top{width:100%;max-width:100%}"
            + ".rgm-top__title{margin:0 0 12px;font-size:16px;font-weight:600;color:var(--title);"
            + "line-height:1.25}"
            + ".rgm-top__grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}"
            + "@media (max-width:640px){.rgm-top__grid{grid-template-columns:1fr}}"
            + ".rgm-top__card{display:flex;flex-direction:column;gap:8px;min-width:0;"
            + "padding:16px;border:1px solid var(--border);border-radius:6px;background:var(--bg)}"
            + ".rgm-top__name{font-size:14px;font-weight:600;color:var(--accent);text-decoration:none;"
            + "overflow:hidden;text-overflow:ellipsis;white-space:nowrap}"
            + ".rgm-top__name:hover{text-decoration:underline}"
            + ".rgm-top__desc{margin:0;font-size:12px;line-height:1.4;color:var(--muted);"
            + "display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}"
            + ".rgm-top__spark{display:block;width:100%;height:40px;overflow:visible}"
            + ".rgm-top__spark path{fill:none;stroke:var(--accent);stroke-width:1.75;"
            + "vector-effect:non-scaling-stroke}"
            + ".rgm-top__meta{display:flex;flex-wrap:wrap;align-items:center;gap:12px;"
            + "margin-top:auto;font-size:12px;color:var(--muted)}"
            + ".rgm-top__lang,.rgm-top__stat{display:inline-flex;align-items:center;gap:4px}"
            + ".rgm-top__dot{width:8px;height:8px;border-radius:50%;flex:0 0 auto}"
            + ".rgm-top__stat svg{display:block}");
    css.append("</style>");
    return css.toString();
  }

  private static String markup(TopRepositoriesModel model) {
    StringBuilder body = new StringBuilder();
    body.append("<div class=\"rgm-top\" data-rgm-top-repos=\"1\">");
    body.append("<h2 class=\"rgm-top__title\">")
        .append(SvgEscape.text(heading(model)))
        .append("</h2>");
    body.append("<div class=\"rgm-top__grid\">");
    String publicBase =
        BadgeBrandLinks.publicBaseFromOwnerPage(model.brandHref(), model.ownerLogin());
    for (TopRepoItem item : model.items()) {
      BadgeMetric metric =
          BadgeMetric.tryParse(item.selectedMetricLabel()).orElse(BadgeMetric.STARS);
      String href =
          SvgEscape.attr(
              BadgeBrandLinks.repositoryTabPage(
                  publicBase, model.ownerLogin(), item.name(), metric));
      body.append("<article class=\"rgm-top__card\">");
      body.append("<a class=\"rgm-top__name\" href=\"")
          .append(href)
          .append("\" target=\"_blank\" rel=\"noopener noreferrer\">")
          .append(SvgEscape.text(item.name()))
          .append("</a>");
      if (model.showDescription() && item.description() != null && !item.description().isBlank()) {
        body.append("<p class=\"rgm-top__desc\">")
            .append(SvgEscape.text(item.description()))
            .append("</p>");
      }
      if (model.showMiniCharts() && !item.sparkline().isEmpty()) {
        String path = SparklinePath.path(item.sparkline(), 240, 40);
        body.append(
                "<svg class=\"rgm-top__spark\" width=\"100%\" height=\"40\" viewBox=\"0 0 240 40\"")
            .append(" preserveAspectRatio=\"none\" aria-hidden=\"true\" focusable=\"false\">")
            .append("<path d=\"")
            .append(path)
            .append("\"/></svg>");
      }
      body.append("<div class=\"rgm-top__meta\">");
      if (model.showLanguage() && item.language() != null && !item.language().isBlank()) {
        body.append("<span class=\"rgm-top__lang\">")
            .append("<span class=\"rgm-top__dot\" style=\"background:")
            .append(SvgEscape.attr(item.languageColor()))
            .append("\"></span>")
            .append(SvgEscape.text(item.language()))
            .append("</span>");
      }
      body.append("<span class=\"rgm-top__stat\">")
          .append(STAR_ICON)
          .append(SvgEscape.text(NumberFormat.format(item.stars())))
          .append("</span>");
      body.append("<span class=\"rgm-top__stat\">")
          .append(FORK_ICON)
          .append(SvgEscape.text(NumberFormat.format(item.forks())))
          .append("</span>");
      body.append("</div></article>");
    }
    body.append("</div></div>");
    return body.toString();
  }
}
