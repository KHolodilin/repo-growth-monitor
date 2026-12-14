package com.kholodilin.repogrowth.catalog.util;

import com.kholodilin.repogrowth.catalog.service.PublicHtmlService;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/** Builds the SPA deep-link suffix after publication gates succeed. */
public final class PublicPageSuffix {
  private PublicPageSuffix() {}

  public static String resolve(
      PublicHtmlService pages,
      String owner,
      String repository,
      Long queryId,
      String topic,
      Long githubId,
      String requestPath,
      String canonicalPath) {
    String suffix =
        requestPath.startsWith(canonicalPath) ? requestPath.substring(canonicalPath.length()) : "";
    if (repository == null) {
      return suffix;
    }
    if (requestPath.endsWith("/traffic/history")) {
      pages.scope(owner, repository, PublicationAccess.Module.TRAFFIC);
      return "/traffic/history";
    }
    if (queryId != null) {
      // HTML shell only needs a published parent definition. Competitor membership is enforced by
      // the SPA/API the same way as in-app navigation; gating F5 on public_scope_verified made
      // reload 404 while click-through still worked for the same URL.
      pages.validateDefinition(owner, repository, false, queryId);
      return "/search-queries/" + queryId + (githubId == null ? "" : "/competitors/" + githubId);
    }
    if (topic != null) {
      pages.validateTopic(owner, repository, decode(topic));
      return "/topics/" + topic + (githubId == null ? "" : "/competitors/" + githubId);
    }
    return suffix;
  }

  private static String decode(String value) {
    return URLDecoder.decode(value, StandardCharsets.UTF_8);
  }
}
