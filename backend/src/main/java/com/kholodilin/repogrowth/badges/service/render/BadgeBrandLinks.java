package com.kholodilin.repogrowth.badges.service.render;

import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.SvgEscape;

/**
 * Shared RGM site URLs and SVG footer chrome for badge brand links. Paths match public pretty
 * routes {@code /{owner}} and {@code /{owner}/{repo}} (same destinations as badge redirects /
 * markdown embeds).
 */
public final class BadgeBrandLinks {
  public static final String FOOTER_LABEL = "Repo Growth Monitor ↗";

  private BadgeBrandLinks() {}

  /** Public owner profile / dashboard page on the RGM site. */
  public static String ownerPage(String publicBase, String ownerLogin) {
    String login = ownerLogin == null ? "" : ownerLogin.trim();
    if (login.isEmpty()) {
      return trimSlash(publicBase);
    }
    return join(publicBase, login);
  }

  /** Public repository page on the RGM site. */
  public static String repositoryPage(String publicBase, String ownerLogin, String repositoryName) {
    String login = ownerLogin == null ? "" : ownerLogin.trim();
    String repo = repositoryName == null ? "" : repositoryName.trim();
    if (login.isEmpty()) {
      return trimSlash(publicBase);
    }
    if (repo.isEmpty()) {
      return ownerPage(publicBase, login);
    }
    return join(publicBase, login + "/" + repo);
  }

  /**
   * Repository page deep-link with the matching public tab: traffic metrics → {@code ?tab=traffic},
   * everything else (stars/forks/…) → {@code ?tab=stats}.
   */
  public static String repositoryTabPage(
      String publicBase, String ownerLogin, String repositoryName, BadgeMetric metric) {
    String page = repositoryPage(publicBase, ownerLogin, repositoryName);
    String tab = metric != null && metric.isTraffic() ? "traffic" : "stats";
    return page + "?tab=" + tab;
  }

  /** Strip {@code /{owner}} from an owner brand href to recover the public site base. */
  public static String publicBaseFromOwnerPage(String ownerPageHref, String ownerLogin) {
    String href = ownerPageHref == null ? "" : ownerPageHref.trim();
    String login = ownerLogin == null ? "" : ownerLogin.trim();
    if (href.isEmpty()) {
      return "";
    }
    if (!login.isEmpty()) {
      String suffix = "/" + login;
      if (href.endsWith(suffix)) {
        return href.substring(0, href.length() - suffix.length());
      }
    }
    return trimSlash(href);
  }

  /** Footer brand text wrapped in a working product link (href + xlink:href). */
  public static String footerLink(String href, int x, int y, String fill, String fontFamily) {
    String safeHref = SvgEscape.attr(href == null ? "" : href);
    return "<a href=\""
        + safeHref
        + "\" xlink:href=\""
        + safeHref
        + "\" target=\"_blank\" rel=\"noopener noreferrer\">"
        + "<text x=\""
        + x
        + "\" y=\""
        + y
        + "\" text-anchor=\"end\" font-family=\""
        + fontFamily
        + "\" font-size=\"11\" fill=\""
        + fill
        + "\">"
        + SvgEscape.text(FOOTER_LABEL)
        + "</text></a>";
  }

  private static String join(String publicBase, String path) {
    String base = trimSlash(publicBase);
    if (base.isEmpty()) {
      return "/" + path;
    }
    return base + "/" + path;
  }

  private static String trimSlash(String value) {
    if (value == null || value.isBlank()) {
      return "";
    }
    return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }
}
