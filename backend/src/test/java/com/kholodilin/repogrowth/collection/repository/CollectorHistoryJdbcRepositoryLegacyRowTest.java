package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.model.LegacyTaskFailureContext;
import com.kholodilin.repogrowth.collection.model.OrphanLegacyRunRow;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

@SuppressWarnings("unchecked")
class CollectorHistoryJdbcRepositoryLegacyRowTest {

  private static final LocalDate DATE = LocalDate.parse("2026-06-01");

  JdbcTemplate jdbc;
  CollectorHistoryJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    repo = new CollectorHistoryJdbcRepository(jdbc);
  }

  @Test
  void legacyTaskContextMapsTypedRow() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getObject("repository_id")).thenReturn(7L);
    when(rs.getString("task_type")).thenReturn("STATS");
    when(rs.getObject("business_date", LocalDate.class)).thenReturn(DATE);
    when(jdbc.query(contains("t.task_type"), any(RowMapper.class), eq(99L)))
        .thenAnswer(inv ->
            List.of(((RowMapper<LegacyTaskFailureContext>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.legacyTaskContext(99L))
        .contains(new LegacyTaskFailureContext(7L, "STATS", DATE));
  }

  @Test
  void orphanRunningRunsMapsTypedRows() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("id")).thenReturn(3L);
    when(rs.getLong("repository_id")).thenReturn(7L);
    when(rs.getObject("business_date", LocalDate.class)).thenReturn(DATE);
    when(jdbc.query(contains("cr.status = 'RUNNING'"), any(RowMapper.class), eq(15_000L)))
        .thenAnswer(
            inv -> List.of(((RowMapper<OrphanLegacyRunRow>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.orphanRunningRuns(15_000))
        .containsExactly(new OrphanLegacyRunRow(3L, 7L, DATE));
  }
}
