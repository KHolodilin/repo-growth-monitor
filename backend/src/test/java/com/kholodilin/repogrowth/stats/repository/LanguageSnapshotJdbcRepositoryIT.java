package com.kholodilin.repogrowth.stats.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.stats.model.LanguageSnapshotState;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class LanguageSnapshotJdbcRepositoryIT extends AbstractPostgresTest {

  private static final Instant FIRST = Instant.parse("2026-12-08T10:00:00Z");
  private static final Instant SECOND = Instant.parse("2026-12-09T10:00:00Z");

  @Autowired LanguageSnapshotJdbcRepository repository;
  @Autowired JdbcClient jdbcClient;

  long repositoryId;

  @BeforeEach
  void seed() {
    wipeRepositoryData(jdbcClient);
    long owner =
        jdbcClient
            .sql(
                "INSERT INTO github_owner(github_id,login,owner_type)"
                    + " VALUES (9301,'LangOwner','USER') RETURNING id")
            .query(Long.class)
            .single();
    repositoryId =
        jdbcClient
            .sql(
                "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled)"
                    + " VALUES (9302,:owner,'langs','LangOwner/langs','PUBLIC',true) RETURNING id")
            .param("owner", owner)
            .query(Long.class)
            .single();
  }

  @Test
  void persistsItemsStateAndKeepsTheNewerSuccessTip() {
    long first =
        repository.insertSnapshotIfAbsent(repositoryId, "obs-1", FIRST, false).orElseThrow();
    repository.insertItems(
        first,
        List.of(new RepositoryLanguageBytes("Java", 40), new RepositoryLanguageBytes("Go", 10)));
    repository.recordSuccess(repositoryId, first, FIRST);

    assertThat(repository.insertSnapshotIfAbsent(repositoryId, "obs-1", FIRST, false)).isEmpty();

    long second =
        repository.insertSnapshotIfAbsent(repositoryId, "obs-2", SECOND, false).orElseThrow();
    repository.insertItems(second, List.of(new RepositoryLanguageBytes("Rust", 7)));
    repository.recordSuccess(repositoryId, second, SECOND);

    LanguageSnapshotState afterSuccess = repository.findState(repositoryId).orElseThrow();
    assertThat(afterSuccess.latestSuccessSnapshotId()).isEqualTo(second);
    assertThat(afterSuccess.lastSuccessAt()).isEqualTo(SECOND);
    assertThat(afterSuccess.lastErrorCode()).isNull();

    Map<Long, RepositoryLanguageSnapshot> latest =
        repository.findLatestSuccessByRepositoryIds(List.of(repositoryId, repositoryId + 99));
    assertThat(latest).containsOnlyKeys(repositoryId);
    assertThat(latest.get(repositoryId).bytesByLanguage())
        .containsExactly(new RepositoryLanguageBytes("Rust", 7));

    long olderReplay =
        repository
            .insertSnapshotIfAbsent(repositoryId, "obs-0", FIRST.minusSeconds(60), true)
            .orElseThrow();
    repository.recordSuccess(repositoryId, olderReplay, FIRST.minusSeconds(60));
    assertThat(repository.findState(repositoryId).orElseThrow().latestSuccessSnapshotId())
        .isEqualTo(second);

    repository.recordFailure(repositoryId, SECOND.plusSeconds(30), "SOURCE_UNAVAILABLE", "timeout");
    LanguageSnapshotState failed = repository.findState(repositoryId).orElseThrow();
    assertThat(failed.latestSuccessSnapshotId()).isEqualTo(second);
    assertThat(failed.lastErrorCode()).isEqualTo("SOURCE_UNAVAILABLE");
    assertThat(failed.lastErrorMessage()).isEqualTo("timeout");
    assertThat(failed.lastAttemptAt()).isEqualTo(SECOND.plusSeconds(30));

    assertThat(repository.findLatestSuccessByRepositoryIds(List.of())).isEmpty();
    assertThat(repository.findState(repositoryId + 99)).isEmpty();
  }
}
