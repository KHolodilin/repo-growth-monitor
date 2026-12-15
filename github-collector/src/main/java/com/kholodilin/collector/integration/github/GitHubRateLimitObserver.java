package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.util.GitHubBanWindow;
import com.kholodilin.collector.util.GitHubHttp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/** Parses GitHub rate-limit headers into the active shared permit state. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubRateLimitObserver {
  private final Clock clock;

  public void observe(String resource, GitHubActivePermit permit, int status, HttpHeaders headers) {
    permit.status = status;
    applyResourceLimits(resource, permit, headers);
    applyRetryAfter(permit, headers);
    applyExhaustion(permit, status);
  }

  private void applyExhaustion(GitHubActivePermit permit, int status) {
    // Conditional GET hit is not primary exhaustion; keep remaining from headers only (TZ §7.4).
    if (status == 304) {
      return;
    }
    if (primaryExhausted(permit, status)) {
      applyPrimaryBan(permit);
      return;
    }
    if (softExhausted(permit)) {
      permit.retry = permit.reset.plusSeconds(2);
    }
  }

  private static boolean primaryExhausted(GitHubActivePermit permit, int status) {
    return permit.remaining != null && permit.remaining == 0 && (status == 403 || status == 429);
  }

  private static boolean softExhausted(GitHubActivePermit permit) {
    return permit.remaining != null
        && permit.remaining == 0
        && permit.reset != null
        && (permit.retry == null || permit.reset.isAfter(permit.retry));
  }

  private void applyPrimaryBan(GitHubActivePermit permit) {
    // Primary exhaustion: earliest send is max(reset+margin, retryAfter) (TZ §6.3 / U13).
    Duration retryAfter =
        permit.retry == null || !permit.retry.isAfter(clock.instant())
            ? null
            : Duration.between(clock.instant(), permit.retry);
    permit.retry =
        GitHubBanWindow.earliestSend(
            clock.instant(), permit.reset, retryAfter, Duration.ofSeconds(2));
  }

  private void applyResourceLimits(
      String resource, GitHubActivePermit permit, HttpHeaders headers) {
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

  private void applyRetryAfter(GitHubActivePermit permit, HttpHeaders headers) {
    String retry = headers.getFirst(HttpHeaders.RETRY_AFTER);
    if (retry == null) {
      return;
    }
    try {
      long seconds = Long.parseLong(retry);
      if (seconds >= 0) {
        permit.retry = clock.instant().plusSeconds(seconds);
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
