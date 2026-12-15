package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

class CollectionCredentialCancelJdbcRepositoryTest {
  JdbcTemplate jdbc;
  CollectionCredentialCancelJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    repo = new CollectionCredentialCancelJdbcRepository(jdbc);
  }

  @Test
  void cancelsActiveWorkForCredentialAndOwner() {
    when(jdbc.update(anyString(), any(Object[].class))).thenReturn(2, 3, 4, 5, 6, 7, 8, 9);
    assertThat(repo.cancelActiveRequestsForCredentialRef("r")).isEqualTo(2);
    assertThat(repo.cancelActiveTasksForCredentialRef("r")).isEqualTo(3);
    assertThat(repo.cancelActiveAttemptsForCredentialRef("r")).isEqualTo(4);
    assertThat(repo.blockDispatchForCredentialRef("r")).isEqualTo(5);
    assertThat(repo.cancelActiveRequestsForOwnerRepositories(9L)).isEqualTo(6);
    assertThat(repo.cancelActiveTasksForOwnerRepositories(9L)).isEqualTo(7);
    assertThat(repo.cancelActiveAttemptsForOwnerRepositories(9L)).isEqualTo(8);
    assertThat(repo.blockDispatchForOwnerRepositories(9L)).isEqualTo(9);
  }

  @Test
  void credentialCancelSqlTargetsOnlyMatchingActiveRows() {
    ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
    when(jdbc.update(sql.capture(), eq("ref-a"))).thenReturn(1);

    repo.cancelActiveRequestsForCredentialRef("ref-a");
    assertThat(sql.getValue())
        .contains("state='ACTIVE'")
        .contains("credential_ref=?")
        .contains("SET state='CANCELLED'");

    repo.cancelActiveTasksForCredentialRef("ref-a");
    assertThat(sql.getValue())
        .contains("r.credential_ref=?")
        .contains("READY")
        .contains("ACCEPTED")
        .contains("RUNNING")
        .contains("RETRY")
        .doesNotContain("SUCCEEDED");

    repo.cancelActiveAttemptsForCredentialRef("ref-a");
    assertThat(sql.getValue())
        .contains("r.credential_ref=?")
        .contains("ASSIGNED")
        .contains("ACCEPTED")
        .contains("RUNNING")
        .doesNotContain("DELIVERED");

    repo.blockDispatchForCredentialRef("ref-a");
    assertThat(sql.getValue())
        .contains("collector_dispatch")
        .contains("state='BLOCKED'")
        .contains("CREDENTIAL_CANCELLED")
        .contains("a.state='CANCELLED'")
        .contains("r.credential_ref=?");
  }

  @Test
  void ownerCancelSqlScopesToOwnerRepositoriesOnly() {
    ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
    when(jdbc.update(sql.capture(), eq(42L))).thenReturn(1);

    repo.cancelActiveRequestsForOwnerRepositories(42L);
    assertThat(sql.getValue())
        .contains("r.state='ACTIVE'")
        .contains("repository WHERE owner_id=?")
        .doesNotContain("credential_ref");

    repo.cancelActiveTasksForOwnerRepositories(42L);
    assertThat(sql.getValue()).contains("repository WHERE owner_id=?").contains("READY");

    repo.cancelActiveAttemptsForOwnerRepositories(42L);
    assertThat(sql.getValue()).contains("repository WHERE owner_id=?").contains("ASSIGNED");

    repo.blockDispatchForOwnerRepositories(42L);
    assertThat(sql.getValue())
        .contains("collector_dispatch")
        .contains("CREDENTIAL_CANCELLED")
        .contains("a.state='CANCELLED'")
        .contains("repository WHERE owner_id=?");

    verify(jdbc, times(4)).update(anyString(), eq(42L));
  }
}
