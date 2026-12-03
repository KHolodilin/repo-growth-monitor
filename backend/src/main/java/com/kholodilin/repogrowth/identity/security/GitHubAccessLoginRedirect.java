package com.kholodilin.repogrowth.identity.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;

/**
 * Whitelist for post-login return to GitHub access SPA routes only. Arbitrary continue URLs are
 * rejected.
 */
public final class GitHubAccessLoginRedirect {

  private static final Pattern OWNER_ACCESS =
      Pattern.compile("^/admin/owners/[A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38}/github-access/?$");

  private static final RequestCache REQUEST_CACHE = new HttpSessionRequestCache();

  private GitHubAccessLoginRedirect() {}

  public static Optional<String> allowedTarget(HttpServletRequest request) {
    String continueParam = request.getParameter("continue");
    if (isAllowed(continueParam)) {
      return Optional.of(normalize(continueParam));
    }
    SavedRequest saved = REQUEST_CACHE.getRequest(request, null);
    if (saved != null && isAllowed(saved.getRedirectUrl())) {
      return Optional.of(pathOnly(saved.getRedirectUrl()));
    }
    String savedUri = request.getParameter("redirect");
    if (isAllowed(savedUri)) {
      return Optional.of(normalize(savedUri));
    }
    return Optional.empty();
  }

  static boolean isAllowed(String raw) {
    if (raw == null || raw.isBlank()) return false;
    String path = pathOnly(raw);
    if ("/admin/github-access".equals(path) || "/admin/github-access/".equals(path)) {
      return true;
    }
    return OWNER_ACCESS.matcher(path).matches();
  }

  private static String pathOnly(String raw) {
    String value = raw.trim();
    int scheme = value.indexOf("://");
    if (scheme >= 0) {
      int pathStart = value.indexOf('/', scheme + 3);
      value = pathStart >= 0 ? value.substring(pathStart) : "/";
    }
    int query = value.indexOf('?');
    if (query >= 0) value = value.substring(0, query);
    int hash = value.indexOf('#');
    if (hash >= 0) value = value.substring(0, hash);
    if (value.length() > 1 && value.endsWith("/")) {
      value = value.substring(0, value.length() - 1);
    }
    return value;
  }

  private static String normalize(String raw) {
    return pathOnly(raw);
  }
}
