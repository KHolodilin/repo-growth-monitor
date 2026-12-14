package com.kholodilin.repogrowth.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class UserExternalIdentityJdbcRepositoryTest {
  JdbcClient jdbc;
  JdbcClient.StatementSpec statement;
  UserExternalIdentityJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcClient.class);
    statement = mock(JdbcClient.StatementSpec.class);
    repo = new UserExternalIdentityJdbcRepository(jdbc);
    when(jdbc.sql(anyString())).thenReturn(statement);
    when(statement.param(anyString(), any())).thenReturn(statement);
  }

  @Test
  void lookupsAndUpsertBindIdentityColumns() {
    JdbcClient.MappedQuerySpec<Long> ids = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(Long.class)).thenReturn(ids);
    when(ids.optional()).thenReturn(Optional.of(7L), Optional.empty(), Optional.of(8L));
    assertThat(repo.findUserId("github", "sub")).contains(7L);
    assertThat(repo.findUserId("github", "missing")).isEmpty();
    assertThat(repo.findUserIdByGitHubId("github", 99L)).contains(8L);

    JdbcClient.MappedQuerySpec<String> logins = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(String.class)).thenReturn(logins);
    when(logins.optional()).thenReturn(Optional.of("acme"), Optional.empty());
    assertThat(repo.findGithubLoginByUserId(7L)).contains("acme");
    assertThat(repo.findGithubLoginByUserId(8L)).isEmpty();

    when(statement.update()).thenReturn(1);
    repo.upsert(7L, "github", "sub", 99L, "acme");
    verify(statement).update();
  }
}
