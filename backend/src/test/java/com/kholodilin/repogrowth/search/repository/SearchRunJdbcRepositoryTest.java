package com.kholodilin.repogrowth.search.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.search.model.SearchRun;
import com.kholodilin.repogrowth.search.model.SearchRunStatus;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

@SuppressWarnings("unchecked")
class SearchRunJdbcRepositoryTest {
  JdbcClient jdbc;
  JdbcClient.StatementSpec statement;
  SearchRunJdbcRepository repo;
  SearchRun row =
      new SearchRun(
          1L,
          2L,
          3L,
          LocalDate.parse("2026-06-01"),
          SearchRunStatus.READY,
          0,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null);

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcClient.class);
    statement = mock(JdbcClient.StatementSpec.class);
    repo = new SearchRunJdbcRepository(jdbc);
    when(jdbc.sql(anyString())).thenReturn(statement);
    when(statement.param(anyString(), any())).thenReturn(statement);
    when(statement.update()).thenReturn(1);
  }

  @Test
  void mutationsAndFinders() {
    repo.insertIgnore(2, 3, LocalDate.parse("2026-06-01"));
    repo.markMissedDays(LocalDate.parse("2026-06-01"), 7);
    JdbcClient.MappedQuerySpec<SearchRun> mapped = mock(JdbcClient.MappedQuerySpec.class);
    when(statement.query(ArgumentMatchers.<RowMapper<SearchRun>>any())).thenReturn(mapped);
    when(mapped.optional()).thenReturn(Optional.of(row));
    when(mapped.list()).thenReturn(List.of(row));
    assertThat(repo.find(2, LocalDate.parse("2026-06-01"))).contains(row);
    assertThat(repo.claim("w", Duration.ofSeconds(5))).contains(row);
    repo.markSuccess(1, 1, 1);
    repo.markFailed(1, "E", "m");
    repo.requeueCompleted(1);
    verify(statement, atLeast(4)).update();
  }
}
