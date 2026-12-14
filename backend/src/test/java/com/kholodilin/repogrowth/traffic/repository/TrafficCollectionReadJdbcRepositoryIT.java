package com.kholodilin.repogrowth.traffic.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJob;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionJobStatus;
import com.kholodilin.repogrowth.traffic.model.TrafficCollectionRun;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class TrafficCollectionReadJdbcRepositoryIT extends AbstractPostgresTest {

  private static final LocalDate OLDER = LocalDate.of(2026, 10, 18);
  private static final LocalDate LATEST = LocalDate.of(2026, 10, 19);

  @Autowired TrafficCollectionReadJdbcRepository repository;
  @Autowired JdbcClient jdbcClient;

  long repositoryId;

  @BeforeEach
  void seed() {
    wipeRepositoryData(jdbcClient);
    long owner =
        jdbcClient
            .sql(
                "INSERT INTO github_owner(github_id,login,owner_type)"
                    + " VALUES (9101,'TrafficOwner','USER') RETURNING id")
            .query(Long.class)
            .single();
    repositoryId =
        jdbcClient
            .sql(
                "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled)"
                    + " VALUES (9202,:owner,'probe','TrafficOwner/probe','PUBLIC',true) RETURNING id")
            .param("owner", owner)
            .query(Long.class)
            .single();
  }

  @Test
  void readsRunsAndJobsWithoutCollectionTypes() {
    long older = insertRun(OLDER, "SUCCESS");
    long latest = insertRun(LATEST, "PARTIAL");
    jdbcClient
        .sql(
            """
            INSERT INTO collection_job (
                collection_run_id, repository_id, job_type, business_date, status, attempt,
                started_at, completed_at, error_code, error_message
            ) VALUES
                (:run, :repo, 'TRAFFIC', :date, 'FAILED', 2, NOW(), NOW(), 'GITHUB_API_ERROR', 'boom'),
                (:run, :repo, 'REFERRERS', :date, 'SUCCESS', 1, NULL, NULL, NULL, NULL)
            """)
        .param("run", latest)
        .param("repo", repositoryId)
        .param("date", LATEST)
        .update();

    TrafficCollectionRun found = repository.find(repositoryId, LATEST).orElseThrow();
    assertThat(found.id()).isEqualTo(latest);
    assertThat(found.status()).isEqualTo("PARTIAL");
    assertThat(found.businessDate()).isEqualTo(LATEST);
    assertThat(found.plannedJobs()).isEqualTo(5);
    assertThat(found.createdAt()).isNotNull();
    assertThat(found.completedAt()).isNull();
    assertThat(repository.find(repositoryId, OLDER).orElseThrow().id()).isEqualTo(older);
    assertThat(repository.find(repositoryId, LATEST.plusDays(1))).isEmpty();

    assertThat(repository.latestForRepository(repositoryId).orElseThrow().id()).isEqualTo(latest);
    assertThat(repository.latestForRepository(repositoryId + 1000)).isEmpty();

    var jobs = repository.findByRun(latest);
    assertThat(jobs)
        .extracting(TrafficCollectionJob::jobType)
        .containsExactly("REFERRERS", "TRAFFIC");
    TrafficCollectionJob traffic = jobs.get(1);
    assertThat(traffic.traffic()).isTrue();
    assertThat(traffic.status()).isEqualTo(TrafficCollectionJobStatus.FAILED);
    assertThat(traffic.attempt()).isEqualTo(2);
    assertThat(traffic.collectionRunId()).isEqualTo(latest);
    assertThat(traffic.repositoryId()).isEqualTo(repositoryId);
    assertThat(traffic.startedAt()).isNotNull();
    assertThat(traffic.completedAt()).isNotNull();
    assertThat(traffic.errorCode()).isEqualTo("GITHUB_API_ERROR");
    assertThat(traffic.errorMessage()).isEqualTo("boom");
    assertThat(jobs.get(0).traffic()).isFalse();
    assertThat(jobs.get(0).startedAt()).isNull();
    assertThat(repository.findByRun(older)).isEmpty();
  }

  private long insertRun(LocalDate date, String status) {
    return jdbcClient
        .sql(
            "INSERT INTO collection_run(repository_id,business_date,status,planned_jobs)"
                + " VALUES (:repo,:date,:status,5) RETURNING id")
        .param("repo", repositoryId)
        .param("date", date)
        .param("status", status)
        .query(Long.class)
        .single();
  }
}
