package com.kholodilin.repogrowth.badges.service.export;

import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.render.TopRepoItem;
import com.kholodilin.repogrowth.common.model.AppSettings;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class EmbedCodeExporter {
  private final AppSettings appSettings;
  private final BadgesSettings badgesSettings;

  public EmbedCodeExporter(AppSettings appSettings, BadgesSettings badgesSettings) {
    this.appSettings = appSettings;
    this.badgesSettings = badgesSettings;
  }

  public String baseUrl() {
    if (badgesSettings.baseUrlOverride() != null && !badgesSettings.baseUrlOverride().isBlank()) {
      return trimSlash(badgesSettings.baseUrlOverride());
    }
    String base = appSettings.baseUrl();
    if (base == null || base.isBlank()) {
      return "";
    }
    return trimSlash(base);
  }

  public String markdown(BadgeRecord badge) {
    String link = redirectUrl(badge.publicId());
    String alt = altText(badge.badgeType());
    if (badge.theme() == BadgeTheme.AUTO) {
      String light = imageUrl(badge.publicId(), BadgeTheme.LIGHT);
      String dark = imageUrl(badge.publicId(), BadgeTheme.DARK);
      String img =
          badge.badgeType() == BadgeType.PORTFOLIO_GROWTH
              ? "<img src=\"" + light + "\" alt=\"" + alt + "\" width=\"100%\">"
              : "<img src=\"" + light + "\" alt=\"" + alt + "\">";
      return "<a href=\""
          + link
          + "\"><picture>"
          + "<source media=\"(prefers-color-scheme: dark)\" srcset=\""
          + dark
          + "\">"
          + img
          + "</picture></a>";
    }
    String image = imageUrl(badge.publicId(), badge.theme());
    if (badge.badgeType() == BadgeType.PORTFOLIO_GROWTH) {
      return "<a href=\""
          + link
          + "\"><img src=\""
          + image
          + "\" alt=\""
          + alt
          + "\" width=\"100%\"></a>";
    }
    return "[![" + alt + "](" + image + ")](" + link + ")";
  }

  public String topRepositoriesTextLayout(
      BadgeRecord badge, List<TopRepoItem> items, String ownerLogin) {
    StringBuilder md = new StringBuilder();
    md.append("### Top repositories\n\n");
    String root = baseUrl();
    for (TopRepoItem item : items) {
      String absolute = root + "/" + ownerLogin + "/" + item.name();
      md.append("#### [").append(item.name()).append("](").append(absolute).append(")\n\n");
      if (item.description() != null && !item.description().isBlank()) {
        md.append(item.description()).append("\n\n");
      }
      md.append("Stars: ")
          .append(item.stars())
          .append(" · Forks: ")
          .append(item.forks())
          .append("\n\n");
    }
    md.append("[View analytics](").append(redirectUrl(badge.publicId())).append(")\n");
    return md.toString();
  }

  public String imageUrl(String publicId, BadgeTheme theme) {
    String url = baseUrl() + "/api/v1/badges/" + publicId + "/image.svg";
    if (theme != null && theme != BadgeTheme.AUTO) {
      url += "?theme=" + theme.name().toLowerCase(Locale.ROOT);
    }
    return url;
  }

  public String redirectUrl(String publicId) {
    String base = baseUrl();
    if (base.isEmpty()) {
      return "/go/" + publicId;
    }
    return base + "/go/" + publicId;
  }

  private static String altText(BadgeType type) {
    return switch (type) {
      case PROFILE -> "Profile stats";
      case REPOSITORY -> "Repository stats";
      case PORTFOLIO_GROWTH -> "Portfolio star growth";
      case TOP_REPOSITORIES -> "Top repositories";
      case VIEW_COUNTER -> "Profile views";
    };
  }

  private static String trimSlash(String value) {
    if (value.endsWith("/")) {
      return value.substring(0, value.length() - 1);
    }
    return value;
  }
}
