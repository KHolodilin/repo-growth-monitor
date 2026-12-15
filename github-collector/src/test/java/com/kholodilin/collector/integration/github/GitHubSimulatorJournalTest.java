package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class GitHubSimulatorJournalTest {
  @Test
  void recordsAndCountsWithoutMutatingSnapshot() {
    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    journal.record(Instant.parse("2026-06-01T12:00:00Z"), "bot", "core", "/repos/a/b", 1, 1, 200);
    journal.record(
        Instant.parse("2026-06-01T12:00:01Z"),
        "bot",
        "search",
        "/search/repositories",
        null,
        1,
        200);
    assertThat(journal.countResource("core")).isEqualTo(1);
    assertThat(journal.countPathPrefix("/search")).isEqualTo(1);
    assertThat(journal.snapshot()).hasSize(2);
    journal.clear();
    assertThat(journal.snapshot()).isEmpty();
  }
}
