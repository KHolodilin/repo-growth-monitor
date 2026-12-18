package com.kholodilin.collector.integration.github;

import java.time.Instant;

/** Backend claim API for one public search or topic page. */
interface PublicPageTransport {
  PublicPageClaim claim(String origin, String key);

  void complete(String origin, String key, String page);

  void release(String origin, String key);

  record PublicPageClaim(String status, String page, Instant retryAt) {}
}
