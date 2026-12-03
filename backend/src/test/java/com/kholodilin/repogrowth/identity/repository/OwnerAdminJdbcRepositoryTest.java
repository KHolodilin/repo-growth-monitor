package com.kholodilin.repogrowth.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

class OwnerAdminJdbcRepositoryTest {

  JdbcClient jdbc;
  JdbcClient.StatementSpec statement;
  OwnerAdminJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcClient.class);
    statement = mock(JdbcClient.StatementSpec.class);
    repo = new OwnerAdminJdbcRepository(jdbc);
    when(jdbc.sql(anyString())).thenReturn(statement);
    when(statement.param(anyString(), any())).thenReturn(statement);
  }

  @Test
  void blankLoginsShortCircuitWithoutQuery() {
    assertThat(repo.findOwnerIdByLogin(null)).isEmpty();
    assertThat(repo.findOwnerIdByLogin("  ")).isEmpty();
    assertThat(repo.findOwnerByLogin(null)).isEmpty();
    assertThat(repo.findOwnerByLogin("")).isEmpty();
  }

  @Test
  @SuppressWarnings("unchecked")
  void isAdminGrantRevokeAndLookups() {
    JdbcClient.MappedQuerySpec<Integer> intQuery = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Integer.class)).thenReturn(intQuery);
    when(intQuery.optional()).thenReturn(Optional.of(1), Optional.empty());
    assertThat(repo.isAdmin(5L, 10L)).isTrue();
    assertThat(repo.isAdmin(5L, 10L)).isFalse();

    when(statement.update()).thenReturn(1, 1, 0);
    repo.grant(5L, 10L);
    verify(statement).update();
    assertThat(repo.revoke(5L, 10L)).isTrue();
    assertThat(repo.revoke(5L, 10L)).isFalse();

    JdbcClient.MappedQuerySpec<Long> longQuery = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Long.class)).thenReturn(longQuery);
    when(longQuery.optional()).thenReturn(Optional.of(10L));
    assertThat(repo.findOwnerIdByLogin(" Orbit ")).contains(10L);

    OwnerAdminAssignment listed =
        new OwnerAdminAssignment(10L, 90050L, "orbit", "USER", true);
    OwnerAdminAssignment found =
        new OwnerAdminAssignment(10L, 90050L, "orbit", "USER", false);
    JdbcClient.MappedQuerySpec<OwnerAdminAssignment> listMapped =
        mock(JdbcClient.MappedQuerySpec.class);
    JdbcClient.MappedQuerySpec<OwnerAdminAssignment> findMapped =
        mock(JdbcClient.MappedQuerySpec.class);
    when(listMapped.list()).thenReturn(List.of(listed));
    when(findMapped.optional()).thenReturn(Optional.of(found));
    when(statement.query(ArgumentMatchers.<RowMapper<OwnerAdminAssignment>>any()))
        .thenReturn(listMapped, findMapped);

    assertThat(repo.listForUser(5L)).containsExactly(listed);
    assertThat(repo.findOwnerByLogin("orbit")).contains(found);
  }

  @Test
  @SuppressWarnings("unchecked")
  void rowMappersPopulateAssignmentFlags() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("owner_id")).thenReturn(10L);
    when(rs.getLong("github_id")).thenReturn(90050L);
    when(rs.getString("login")).thenReturn("orbit");
    when(rs.getString("owner_type")).thenReturn("USER");

    AtomicReference<OwnerAdminAssignment> captured = new AtomicReference<>();
    JdbcClient.MappedQuerySpec<OwnerAdminAssignment> mappedQuery =
        mock(JdbcClient.MappedQuerySpec.class);
    when(mappedQuery.list()).thenAnswer(inv -> List.of(captured.get()));
    when(mappedQuery.optional()).thenAnswer(inv -> Optional.ofNullable(captured.get()));
    when(statement.query(ArgumentMatchers.<RowMapper<OwnerAdminAssignment>>any()))
        .thenAnswer(
            invocation -> {
              RowMapper<OwnerAdminAssignment> mapper = invocation.getArgument(0);
              captured.set(mapper.mapRow(rs, 0));
              return mappedQuery;
            });

    assertThat(repo.listForUser(5L))
        .singleElement()
        .satisfies(row -> assertThat(row.canManageGitHubAccess()).isTrue());
    assertThat(repo.findOwnerByLogin("orbit"))
        .get()
        .satisfies(row -> assertThat(row.canManageGitHubAccess()).isFalse());
  }
}
