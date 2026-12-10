package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.GitHubHttp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class GitHubRateLimitObserverTest {
  GitHubRateLimitObserver observer =
      new GitHubRateLimitObserver(
          java.time.Clock.fixed(
              java.time.Instant.parse("2026-01-01T00:00:00Z"), java.time.ZoneOffset.UTC));

  private GitHubActivePermit permit() {
    return new GitHubActivePermit(UUID.randomUUID(), () -> {}, (id, active) -> {}, () -> {});
  }

  @Test
  void copiesStatusAndRemainingWhenResourceMatches() {
    GitHubActivePermit permit = permit();
    HttpHeaders headers = new HttpHeaders();
    headers.set(GitHubHttp.RATE_LIMIT_RESOURCE, "core");
    headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "12");
    headers.set(GitHubHttp.RATE_LIMIT_RESET, "2000000000");
    observer.observe("core", permit, 200, headers);
    assertThat(permit.status).isEqualTo(200);
    assertThat(permit.remaining).isEqualTo(12L);
    assertThat(permit.reset).isEqualTo(Instant.ofEpochSecond(2000000000L));
  }

  @Test
  void ignoresLimitsForOtherResources() {
    GitHubActivePermit permit = permit();
    HttpHeaders headers = new HttpHeaders();
    headers.set(GitHubHttp.RATE_LIMIT_RESOURCE, "search");
    headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "0");
    headers.set(GitHubHttp.RATE_LIMIT_RESET, "2000000000");
    observer.observe("core", permit, 200, headers);
    assertThat(permit.remaining).isNull();
    assertThat(permit.reset).isNull();
  }

  @Test
  void zeroRemainingPromotesResetOntoRetry() {
    GitHubActivePermit permit = permit();
    HttpHeaders headers = new HttpHeaders();
    headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "0");
    headers.set(GitHubHttp.RATE_LIMIT_RESET, "2000000000");
    observer.observe("core", permit, 403, headers);
    assertThat(permit.retry).isEqualTo(Instant.ofEpochSecond(2000000000L));
  }

  @Test
  void retryAfterSupportsSecondsAndHttpDate() {
    GitHubActivePermit seconds = permit();
    HttpHeaders numeric = new HttpHeaders();
    numeric.set(HttpHeaders.RETRY_AFTER, "30");
    observer.observe("core", seconds, 429, numeric);
    assertThat(seconds.retry).isEqualTo(Instant.parse("2026-01-01T00:00:30Z"));

    GitHubActivePermit dated = permit();
    HttpHeaders httpDate = new HttpHeaders();
    httpDate.set(HttpHeaders.RETRY_AFTER, "Wed, 21 Oct 2015 07:28:00 GMT");
    observer.observe("core", dated, 429, httpDate);
    assertThat(dated.retry).isEqualTo(Instant.parse("2015-10-21T07:28:00Z"));
  }

  @Test
  void malformedNumericHeadersAreIgnored() {
    GitHubActivePermit permit = permit();
    HttpHeaders headers = new HttpHeaders();
    headers.set(GitHubHttp.RATE_LIMIT_REMAINING, "nope");
    headers.set(GitHubHttp.RATE_LIMIT_RESET, "nope");
    headers.set(HttpHeaders.RETRY_AFTER, "not-a-date");
    observer.observe("core", permit, 200, headers);
    assertThat(permit.remaining).isNull();
    assertThat(permit.reset).isNull();
    assertThat(permit.retry).isNull();
  }
}
