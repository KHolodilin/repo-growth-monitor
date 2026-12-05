package com.kholodilin.collector.integration.github;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.http.HttpHeaders;

/** Parses GitHub rate-limit headers into the active shared permit state. */
final class GitHubRateLimitObserver {
  private final String resource;

  GitHubRateLimitObserver(String resource) {
    this.resource = resource;
  }

  void observe(GitHubRequestLimiter.ActivePermit permit, int status, HttpHeaders headers) {
    permit.status = status;
    applyResourceLimits(permit, headers);
    applyRetryAfter(permit, headers);
    if (permit.remaining != null
        && permit.remaining == 0
        && permit.reset != null
        && (permit.retry == null || permit.reset.isAfter(permit.retry))) {
      permit.retry = permit.reset;
    }
  }

  private void applyResourceLimits(GitHubRequestLimiter.ActivePermit permit, HttpHeaders headers) {
    String observed = headers.getFirst(GitHubHttp.RATE_LIMIT_RESOURCE);
    if (observed != null && !observed.equals(resource)) {
      return;
    }
    permit.remaining = nonnegative(headers.getFirst(GitHubHttp.RATE_LIMIT_REMAINING));
    Long reset = nonnegative(headers.getFirst(GitHubHttp.RATE_LIMIT_RESET));
    if (reset != null) {
      try {
        permit.reset = Instant.ofEpochSecond(reset);
      } catch (RuntimeException ignored) {
        // Keep prior reset when the header is malformed.
      }
    }
  }

  private void applyRetryAfter(GitHubRequestLimiter.ActivePermit permit, HttpHeaders headers) {
    String retry = headers.getFirst(HttpHeaders.RETRY_AFTER);
    if (retry == null) {
      return;
    }
    try {
      long seconds = Long.parseLong(retry);
      if (seconds >= 0) {
        permit.retry = Instant.now().plusSeconds(seconds);
      }
    } catch (RuntimeException numeric) {
      try {
        permit.retry = ZonedDateTime.parse(retry, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
      } catch (RuntimeException ignored) {
        // Leave retry unset when Retry-After cannot be parsed.
      }
    }
  }

  private static Long nonnegative(String value) {
    try {
      long parsed = Long.parseLong(value);
      return parsed < 0 ? null : parsed;
    } catch (RuntimeException ignored) {
      return null;
    }
  }
}
