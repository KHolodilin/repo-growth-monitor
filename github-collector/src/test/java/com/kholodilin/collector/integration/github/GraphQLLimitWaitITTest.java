package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/**
 * IT21-shaped: GraphQL HTTP 200 with rate-limit error sets WAIT on the active permit without
 * treating the batch as a successful snapshot; a later report reconciles remaining.
 */
class GraphQLLimitWaitITTest {

  @Test
  void graphql200LimitErrorDefersSendWithoutFalseSuccess() {
    Clock clock = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    GitHubRateLimitObserver observer = new GitHubRateLimitObserver(clock);
    GitHubActivePermit permit =
        new GitHubActivePermit(UUID.randomUUID(), () -> {}, (id, active) -> {}, () -> {});
    HttpHeaders headers = new HttpHeaders();
    headers.set("X-RateLimit-Remaining", "0");
    headers.set("X-RateLimit-Reset", "1780348800");
    headers.set(HttpHeaders.RETRY_AFTER, "90");

    observer.observe("graphql", permit, 200, headers);

    assertThat(permit.remaining).isZero();
    Instant earliest =
        com.kholodilin.collector.util.GitHubBanWindow.earliestSend(
            clock.instant(),
            permit.reset,
            Duration.ofSeconds(90),
            Duration.ofSeconds(2));
    assertThat(permit.retry).isEqualTo(earliest);
    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    journal.record(clock.instant(), "node-a", "graphql", "/graphql", null, 0, 200);
    assertThat(journal.snapshot()).hasSize(1);
    assertThat(journal.snapshot().getFirst().cost()).isZero();
  }
}