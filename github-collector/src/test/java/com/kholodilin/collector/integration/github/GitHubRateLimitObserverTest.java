package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class GitHubRateLimitObserverTest {
  GitHubRateLimitObserver observer = new GitHubRateLimitObserver("core");

  private GitHubRequestLimiter.ActivePermit permit() {
    return new GitHubRequestLimiter.ActivePermit(
        UUID.randomUUID(), () -> {}, (id, active) -> {}, () -> {});
  }

  @Test
  void mismatchedResourceLeavesPriorLimitsUntouched() {
    GitHubRequestLimiter.ActivePermit permit = permit();
    permit.remaining = 9L;
    HttpHeaders headers = new HttpHeaders();
    headers.set(GitHubHttp.RATE_LIMIT_RESOURCE, "search");
    headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "0");
    headers.set(GitHubHttp.RATE_LIMIT_RESET, "2000000000");

    observer.observe(permit, 200, headers);

    assertThat(permit.status).isEqualTo(200);
    assertThat(permit.remaining).isEqualTo(9L);
    assertThat(permit.reset).isNull();
  }

  @Test
  void zeroRemainingPromotesResetOntoRetryWhenRetryIsEarlierOrMissing() {
    GitHubRequestLimiter.ActivePermit permit = permit();
    HttpHeaders headers = new HttpHeaders();
    headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "0");
    headers.set(GitHubHttp.RATE_LIMIT_RESET, "2000000000");

    observer.observe(permit, 403, headers);

    assertThat(permit.remaining).isZero();
    assertThat(permit.reset).isEqualTo(Instant.ofEpochSecond(2000000000L));
    assertThat(permit.retry).isEqualTo(permit.reset);

    permit.retry = Instant.ofEpochSecond(1999999999L);
    observer.observe(permit, 403, headers);
    assertThat(permit.retry).isEqualTo(permit.reset);
  }

  @Test
  void malformedNumericHeadersAndRetryAfterFallbacksAreIgnoredGracefully() {
    GitHubRequestLimiter.ActivePermit permit = permit();
    HttpHeaders headers = new HttpHeaders();
    headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "nope");
    headers.set(GitHubHttp.RATE_LIMIT_RESET, "-1");
    headers.set(HttpHeaders.RETRY_AFTER, "not-a-date");

    observer.observe(permit, 429, headers);

    assertThat(permit.remaining).isNull();
    assertThat(permit.reset).isNull();
    assertThat(permit.retry).isNull();
  }

  @Test
  void retryAfterAcceptsSecondsAndRfc1123Dates() {
    GitHubRequestLimiter.ActivePermit seconds = permit();
    HttpHeaders numeric = new HttpHeaders();
    numeric.set(HttpHeaders.RETRY_AFTER, "12");
    Instant before = Instant.now();
    observer.observe(seconds, 429, numeric);
    assertThat(seconds.retry).isAfterOrEqualTo(before.plusSeconds(12));

    GitHubRequestLimiter.ActivePermit dated = permit();
    Instant when = Instant.parse("2030-06-01T12:00:00Z");
    HttpHeaders rfc = new HttpHeaders();
    rfc.set(
        HttpHeaders.RETRY_AFTER,
        DateTimeFormatter.RFC_1123_DATE_TIME.format(when.atZone(ZoneOffset.UTC)));
    observer.observe(dated, 429, rfc);
    assertThat(dated.retry).isEqualTo(when);
  }

  @Test
  void negativeRetryAfterSecondsAreIgnored() {
    GitHubRequestLimiter.ActivePermit permit = permit();
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, "-3");
    observer.observe(permit, 429, headers);
    assertThat(permit.retry).isNull();
  }
}
