package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.BadgeRenderModel;
import com.kholodilin.repogrowth.badges.model.render.BadgeThemeColors;
import com.kholodilin.repogrowth.badges.model.render.LanguageShareItem;
import com.kholodilin.repogrowth.badges.model.render.MostUsedLanguagesModel;
import com.kholodilin.repogrowth.badges.util.SharePercentages;
import com.kholodilin.repogrowth.badges.util.render.BadgeBrandLinks;
import com.kholodilin.repogrowth.badges.util.render.BadgeFooterTexts;
import com.kholodilin.repogrowth.badges.util.render.BadgeSvgDividers;
import com.kholodilin.repogrowth.badges.util.render.BadgeSvgPrimitives;
import com.kholodilin.repogrowth.badges.util.render.MostUsedLanguagesLayout;
import com.kholodilin.repogrowth.badges.util.render.MostUsedLanguagesLayout.Entry;
import com.kholodilin.repogrowth.badges.util.render.MostUsedLanguagesLayout.Layout;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Most used languages SVG (width 360): composite share bar plus a two-column legend with language
 * dots and percents. Status marks (Partial X/Y, Outdated) are drawn inside the card.
 */
@Service
public class MostUsedLanguagesSvgRenderer implements SvgBadgeRenderer {
  private static final int WIDTH = MostUsedLanguagesLayout.WIDTH;
  private static final int PAD = MostUsedLanguagesLayout.PAD;
  private static final String CLIP_ID = "rgm-languages-bar";

  @Override
  public BadgeType type() {
    return BadgeType.MOST_USED_LANGUAGES;
  }

  @Override
  public String render(BadgeRenderModel model) {
    if (!(model instanceof MostUsedLanguagesModel languages)) {
      throw new IllegalArgumentException("MostUsedLanguagesModel required");
    }
    BadgeThemeColors colors = BadgeThemeColors.of(languages.theme());
    Layout layout = MostUsedLanguagesLayout.measure(languages);
    StringBuilder svg = new StringBuilder();
    svg.append(
        BadgeSvgPrimitives.openCard(
            WIDTH,
            layout.height(),
            MostUsedLanguagesLayout.RX,
            colors.background(),
            colors.border(),
            languages.title(),
            description(languages)));
    svg.append(
        BadgeSvgPrimitives.text(
            PAD, layout.titleY(), 16, "700", colors.title(), languages.title()));
    if (layout.ownerY() > 0) {
      svg.append(
          BadgeSvgPrimitives.text(
              PAD, layout.ownerY(), 12, "600", colors.accent(), languages.ownerLogin()));
    }
    if (languages.hasData()) {
      appendBar(svg, languages, layout.barY());
      layout.entries().forEach(entry -> appendEntry(svg, entry, colors));
    } else {
      svg.append(
          BadgeSvgPrimitives.text(
              PAD, layout.messageY(), 12, null, colors.muted(), layout.message()));
    }
    if (layout.statusY() > 0) {
      svg.append(
          BadgeSvgPrimitives.text(
              PAD, layout.statusY(), 11, "600", colors.muted(), layout.status()));
    }
    appendFooter(svg, languages, layout, colors);
    return svg.append("</svg>").toString();
  }

  private static void appendBar(StringBuilder svg, MostUsedLanguagesModel model, int barY) {
    int barWidth = MostUsedLanguagesLayout.CONTENT_WIDTH;
    int barHeight = MostUsedLanguagesLayout.BAR_HEIGHT;
    svg.append("<clipPath id=\"")
        .append(CLIP_ID)
        .append("\"><rect x=\"")
        .append(PAD)
        .append("\" y=\"")
        .append(barY)
        .append("\" width=\"")
        .append(barWidth)
        .append("\" height=\"")
        .append(barHeight)
        .append("\" rx=\"")
        .append(barHeight / 2)
        .append("\"/></clipPath><g clip-path=\"url(#")
        .append(CLIP_ID)
        .append(")\">");
    List<LanguageShareItem> items = MostUsedLanguagesLayout.items(model);
    double cumulative = 0;
    for (int i = 0; i < items.size(); i++) {
      LanguageShareItem item = items.get(i);
      double start = cumulative;
      cumulative += item.share();
      double end = i == items.size() - 1 ? 1.0 : Math.min(cumulative, 1.0);
      double width = (end - start) * barWidth;
      if (width <= 0) {
        continue;
      }
      svg.append("<rect x=\"")
          .append(fixed(PAD + start * barWidth))
          .append("\" y=\"")
          .append(barY)
          .append("\" width=\"")
          .append(fixed(width))
          .append("\" height=\"")
          .append(barHeight)
          .append("\" fill=\"")
          .append(SvgEscape.attr(item.color()))
          .append("\"/>");
    }
    svg.append("</g>");
  }

  private static void appendEntry(StringBuilder svg, Entry entry, BadgeThemeColors colors) {
    LanguageShareItem item = entry.item();
    svg.append("<circle cx=\"")
        .append(entry.x() + 5)
        .append("\" cy=\"")
        .append(entry.y() - 4)
        .append("\" r=\"5\" fill=\"")
        .append(SvgEscape.attr(item.color()))
        .append("\"/>");
    int lineY = entry.y();
    for (String line : entry.nameLines()) {
      svg.append(BadgeSvgPrimitives.text(entry.x() + 16, lineY, 12, null, colors.title(), line));
      lineY += MostUsedLanguagesLayout.LINE_HEIGHT;
    }
    svg.append(
        BadgeSvgPrimitives.endText(
            entry.x() + entry.width(),
            entry.y(),
            12,
            "600",
            colors.value(),
            SharePercentages.format(item.hundredths(), item.bytes() > 0)));
  }

  private static void appendFooter(
      StringBuilder svg, MostUsedLanguagesModel model, Layout layout, BadgeThemeColors colors) {
    svg.append(BadgeSvgDividers.edge(layout.footerDividerY(), colors, WIDTH));
    String left = BadgeFooterTexts.left("", model.dataDate());
    if (!left.isEmpty()) {
      svg.append(BadgeSvgPrimitives.text(PAD, layout.footerY(), 11, null, colors.muted(), left));
    }
    svg.append(
        BadgeBrandLinks.footerLink(
            model.brandHref(),
            WIDTH - PAD,
            layout.footerY(),
            colors.muted(),
            BadgeSvgPrimitives.FONT));
  }

  private static String description(MostUsedLanguagesModel model) {
    String owner = model.ownerLogin().isBlank() ? "" : " for " + model.ownerLogin();
    if (!model.hasData()) {
      return "Most used languages" + owner + ": " + model.status().label() + ".";
    }
    String rows =
        MostUsedLanguagesLayout.items(model).stream()
            .map(item ->
                item.name() + " " + SharePercentages.format(item.hundredths(), item.bytes() > 0))
            .collect(Collectors.joining(", "));
    return "Most used languages" + owner + ": " + rows + ".";
  }

  private static String fixed(double value) {
    return String.format(Locale.ROOT, "%.2f", value);
  }
}
