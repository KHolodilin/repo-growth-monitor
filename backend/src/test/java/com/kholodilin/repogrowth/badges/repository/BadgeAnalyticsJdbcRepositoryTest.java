package com.kholodilin.repogrowth.badges.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class BadgeAnalyticsJdbcRepositoryTest {
  @Test
  void upsertsAndMapsRangeQueriesIncludingMultiBadge() throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    BadgeAnalyticsJdbcRepository repo = new BadgeAnalyticsJdbcRepository(jdbc);
    LocalDate day = LocalDate.of(2024, 1, 2);
    repo.incrementLoads(3L, day);
    repo.incrementClicks(3L, day);
    verify(jdbc, times(2)).update(anyString(), eq(3L), eq(day));

    AtomicReference<RowMapper<?>> mapper = new AtomicReference<>();
    when(jdbc.query(anyString(), any(RowMapper.class), eq(3L), eq(day), eq(day)))
        .thenAnswer(inv -> {
          RowMapper<?> rm = inv.getArgument(1);
          mapper.set(rm);
          ResultSet rs = mock(ResultSet.class);
          when(rs.getObject("stat_date", LocalDate.class)).thenReturn(day);
          when(rs.getLong("loads")).thenReturn(1L);
          when(rs.getLong("clicks")).thenReturn(2L);
          return List.of(rm.mapRow(rs, 0));
        });
    assertThat(repo.range(3L, day, day))
        .containsExactly(new BadgeAnalyticsJdbcRepository.DailyAggregate(day, 1, 2));

    assertThat(repo.rangeForBadges(List.of(), day, day)).isEmpty();
    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
        .thenAnswer(inv -> {
          RowMapper<?> rm = inv.getArgument(1);
          ResultSet rs = mock(ResultSet.class);
          when(rs.getObject("stat_date", LocalDate.class)).thenReturn(day);
          when(rs.getLong("loads")).thenReturn(4L);
          when(rs.getLong("clicks")).thenReturn(5L);
          return List.of(rm.mapRow(rs, 0));
        });
    assertThat(repo.rangeForBadges(List.of(1L, 2L), day, day))
        .containsExactly(new BadgeAnalyticsJdbcRepository.DailyAggregate(day, 4, 5));

    when(jdbc.update(anyString(), eq(day))).thenReturn(2);
    assertThat(repo.deleteOlderThan(day)).isEqualTo(2);
    when(jdbc.update(anyString(), eq(3L))).thenReturn(1);
    assertThat(repo.deleteForBadge(3L)).isEqualTo(1);
  }
}
