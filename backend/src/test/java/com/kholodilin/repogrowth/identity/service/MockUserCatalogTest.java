package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

@ExtendWith(MockitoExtension.class)
class MockUserCatalogTest {

  @Mock UserAccountService users;
  @Mock JdbcClient jdbc;
  @Mock JdbcClient.StatementSpec statement;
  @Mock JdbcClient.MappedQuerySpec<MockUserDefinition> query;

  @Test
  void loadsUsersAndSkipsSyncWhenNotMock() {
    AuthSettings settings = new AuthSettings(Duration.ofHours(1), Duration.ofHours(2), null, false);
    MockUserCatalog catalog = new MockUserCatalog(settings, users, canonicalUsers());
    assertThat(catalog.find(null)).isEmpty();
    assertThat(catalog.find("admin")).isPresent();
    assertThat(catalog.all()).hasSize(5);
    assertThat(catalog.find("admin").orElseThrow().githubId()).isEqualTo(99_000_002L);
    assertThat(catalog.find("newcomer").orElseThrow().legacyIdentity()).isNull();
    assertThat(catalog.find("newcomer").orElseThrow().githubId()).isEqualTo(99_000_099L);
    catalog.syncMissingUsers();
    verify(users, never())
        .ensureMockUser(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString());
  }

  @Test
  void requireSyncedCreatesUser() {
    AuthSettings settings = new AuthSettings(Duration.ofHours(8), Duration.ofHours(24), null, true);
    MockUserCatalog catalog = new MockUserCatalog(settings, users, canonicalUsers());
    AppUser user =
        new AppUser(
            1L,
            "mock",
            "user",
            "Mock User",
            true,
            null,
            Instant.now(),
            Instant.now(),
            List.of(AppRole.USER));
    when(users.ensureMockUser(
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString()))
        .thenReturn(user);
    assertThat(catalog.requireSynced("user")).isEqualTo(user);
    assertThatThrownBy(() -> catalog.requireSynced("missing"))
        .isInstanceOf(IllegalArgumentException.class);
    catalog.syncMissingUsers();
    verify(users).ensureMockUser("mock", "admin", "Mock Admin");
    verify(users, never()).ensureMockUser("mock", "newcomer", "Mock Newcomer");
    verify(users)
        .linkExternalIdentity(
            org.mockito.ArgumentMatchers.eq(1L),
            org.mockito.ArgumentMatchers.eq("github-mock"),
            org.mockito.ArgumentMatchers.eq("99000002"),
            org.mockito.ArgumentMatchers.eq(99_000_002L),
            org.mockito.ArgumentMatchers.eq("admin"));
  }

  @Test
  void emptyFixedCatalog() {
    AuthSettings settings = new AuthSettings(Duration.ofHours(8), Duration.ofHours(24), null, true);
    assertThat(new MockUserCatalog(settings, users, Map.of()).all()).isEmpty();
  }

  @Test
  void defaultGithubIdIsStablePositive() {
    assertThat(MockUserCatalog.defaultGithubId("on")).isPositive();
    assertThat(MockUserCatalog.defaultGithubId("on"))
        .isEqualTo(MockUserCatalog.defaultGithubId("on"));
  }

  @Test
  void missingDemoMockLoginTableYieldsEmptyCatalog() {
    AuthSettings settings = new AuthSettings(Duration.ofHours(8), Duration.ofHours(24), null, true);
    SQLException missing = new SQLException("relation \"demo_mock_login\" does not exist", "42P01");
    when(jdbc.sql(any(String.class))).thenReturn(statement);
    when(statement.query(any(RowMapper.class))).thenReturn(query);
    when(query.list()).thenThrow(new BadSqlGrammarException("select", "sql", missing));

    MockUserCatalog catalog = new MockUserCatalog(settings, users, jdbc);
    assertThat(catalog.all()).isEmpty();
  }

  @Test
  void nonMissingSqlErrorsAreRethrown() {
    AuthSettings settings = new AuthSettings(Duration.ofHours(8), Duration.ofHours(24), null, true);
    when(jdbc.sql(any(String.class))).thenReturn(statement);
    when(statement.query(any(RowMapper.class))).thenReturn(query);
    when(query.list()).thenThrow(new IllegalStateException("connection refused"));

    MockUserCatalog catalog = new MockUserCatalog(settings, users, jdbc);
    assertThatThrownBy(catalog::all)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("connection refused");
  }

  @Test
  void detectsMissingTableBySqlStateAndMessage() {
    assertThat(
            MockUserCatalog.isMissingDemoMockLoginTable(
                new SQLException("relation \"demo_mock_login\" does not exist", "42P01")))
        .isTrue();
    assertThat(
            MockUserCatalog.isMissingDemoMockLoginTable(
                new IllegalStateException("connection refused")))
        .isFalse();
  }

  private static Map<String, MockUserDefinition> canonicalUsers() {
    Map<String, MockUserDefinition> map = new LinkedHashMap<>();
    map.put(
        "user",
        new MockUserDefinition(
            "user",
            "user",
            "Mock User",
            true,
            99_000_001L,
            "user",
            new LegacyIdentity("mock", "user")));
    map.put(
        "admin",
        new MockUserDefinition(
            "admin",
            "admin",
            "Mock Admin",
            true,
            99_000_002L,
            "admin",
            new LegacyIdentity("mock", "admin")));
    map.put(
        "admin2",
        new MockUserDefinition(
            "admin2",
            "admin2",
            "Mock Owner Admin",
            true,
            99_000_003L,
            "admin2",
            new LegacyIdentity("mock", "admin2")));
    map.put(
        "blocked",
        new MockUserDefinition(
            "blocked",
            "blocked",
            "Mock Blocked",
            false,
            99_000_004L,
            "blocked",
            new LegacyIdentity("mock", "blocked")));
    map.put(
        "newcomer",
        new MockUserDefinition(
            "newcomer", "newcomer", "Mock Newcomer", true, 99_000_099L, "newcomer", null));
    return map;
  }
}
