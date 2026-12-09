package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.util.render.TopRepositoriesHtmlCards;
import org.springframework.stereotype.Service;

/**
 * GitHub Pinned–like responsive HTML widget for Top repositories badges. Used for public embed
 * (iframe) and admin preview — not SVG.
 */
@Service
public class TopRepositoriesHtmlRenderer {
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
    return TopRepositoriesHtmlCards.markup(model, heading(model));
  }
}
