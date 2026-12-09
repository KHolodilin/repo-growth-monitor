package com.kholodilin.repogrowth.badges.util;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.NumberFormat;
import com.kholodilin.repogrowth.badges.model.SvgEscape;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.badges.model.render.TopRepositoriesModel;
import com.kholodilin.repogrowth.badges.service.render.BadgeBrandLinks;
import com.kholodilin.repogrowth.badges.service.render.SparklinePath;

/** HTML card markup for Top repositories widgets. */
public final class TopRepositoriesHtmlCards {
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

  private TopRepositoriesHtmlCards() {}

  public static String markup(TopRepositoriesModel model, String heading) {
    StringBuilder body = new StringBuilder();
    body.append("<div class=\"rgm-top\" data-rgm-top-repos=\"1\">");
    body.append("<h2 class=\"rgm-top__title\">").append(SvgEscape.text(heading)).append("</h2>");
    body.append("<div class=\"rgm-top__grid\">");
    String publicBase =
        BadgeBrandLinks.publicBaseFromOwnerPage(model.brandHref(), model.ownerLogin());
    for (TopRepoItem item : model.items()) {
      body.append(card(model, item, publicBase));
    }
    body.append("</div></div>");
    return body.toString();
  }

  private static String card(TopRepositoriesModel model, TopRepoItem item, String publicBase) {
    BadgeMetric metric = BadgeMetric.tryParse(item.selectedMetricLabel()).orElse(BadgeMetric.STARS);
    String href =
        SvgEscape.attr(
            BadgeBrandLinks.repositoryTabPage(publicBase, model.ownerLogin(), item.name(), metric));
    StringBuilder body = new StringBuilder();
    body.append("<article class=\"rgm-top__card\">");
    body.append("<a class=\"rgm-top__name\" href=\"")
        .append(href)
        .append("\" target=\"_blank\" rel=\"noopener noreferrer\">")
        .append(SvgEscape.text(item.name()))
        .append("</a>");
    appendDescription(body, model, item);
    appendSpark(body, model, item);
    body.append("<div class=\"rgm-top__meta\">");
    appendLanguage(body, model, item);
    body.append("<span class=\"rgm-top__stat\">")
        .append(STAR_ICON)
        .append(SvgEscape.text(NumberFormat.format(item.stars())))
        .append("</span>");
    body.append("<span class=\"rgm-top__stat\">")
        .append(FORK_ICON)
        .append(SvgEscape.text(NumberFormat.format(item.forks())))
        .append("</span>");
    body.append("</div></article>");
    return body.toString();
  }

  private static void appendDescription(
      StringBuilder body, TopRepositoriesModel model, TopRepoItem item) {
    if (model.showDescription() && item.description() != null && !item.description().isBlank()) {
      body.append("<p class=\"rgm-top__desc\">")
          .append(SvgEscape.text(item.description()))
          .append("</p>");
    }
  }

  private static void appendSpark(
      StringBuilder body, TopRepositoriesModel model, TopRepoItem item) {
    if (model.showMiniCharts() && !item.sparkline().isEmpty()) {
      String path = SparklinePath.path(item.sparkline(), 240, 40);
      body.append(
              "<svg class=\"rgm-top__spark\" width=\"100%\" height=\"40\" viewBox=\"0 0 240 40\"")
          .append(" preserveAspectRatio=\"none\" aria-hidden=\"true\" focusable=\"false\">")
          .append("<path d=\"")
          .append(path)
          .append("\"/></svg>");
    }
  }

  private static void appendLanguage(
      StringBuilder body, TopRepositoriesModel model, TopRepoItem item) {
    if (model.showLanguage() && item.language() != null && !item.language().isBlank()) {
      body.append("<span class=\"rgm-top__lang\">")
          .append("<span class=\"rgm-top__dot\" style=\"background:")
          .append(SvgEscape.attr(item.languageColor()))
          .append("\"></span>")
          .append(SvgEscape.text(item.language()))
          .append("</span>");
    }
  }
}
