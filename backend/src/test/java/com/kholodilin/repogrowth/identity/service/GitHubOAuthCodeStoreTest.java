package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GitHubOAuthCodeStoreTest {

  @Test
  void issueAndConsumeOnce() {
    Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
    GitHubOAuthCodeStore store = new GitHubOAuthCodeStore(clock, Duration.ofMinutes(5));
    String code =
        store.issue("client", "https://app/cb", 99L, "admin", "Admin", "challenge", "S256");
    Optional<GitHubOAuthCodeStore.IssuedCode> first = store.consume(code);
    assertThat(first).isPresent();
    assertThat(first.orElseThrow().githubId()).isEqualTo(99L);
    assertThat(first.orElseThrow().login()).isEqualTo("admin");
    assertThat(first.orElseThrow().codeChallenge()).isEqualTo("challenge");
    assertThat(store.consume(code)).isEmpty();
    assertThat(store.consume(null)).isEmpty();
    assertThat(store.consume(" ")).isEmpty();
    assertThat(store.consume("missing")).isEmpty();
  }

  @Test
  void rejectsExpiredCodes() {
    Instant start = Instant.parse("2026-01-01T00:00:00Z");
    MutableClock clock = new MutableClock(start);
    GitHubOAuthCodeStore store = new GitHubOAuthCodeStore(clock, Duration.ofSeconds(30));
    String code = store.issue("client", "https://app/cb", 1L, "u", "U", null, null);
    clock.set(start.plusSeconds(31));
    assertThat(store.consume(code)).isEmpty();
  }

  private static final class MutableClock extends Clock {
    private Instant instant;

    private MutableClock(Instant instant) {
      this.instant = instant;
    }

    void set(Instant instant) {
      this.instant = instant;
    }

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return instant;
    }
  }
}
