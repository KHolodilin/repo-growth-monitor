package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class DemoSeedParameterInserterTest {

  @Test
  void writeBindsPresetAndCounts() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    PreparedStatement prepared = mock(PreparedStatement.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.prepareStatement(contains("INSERT INTO demo_seed_config")))
        .thenReturn(prepared);
    when(prepared.executeUpdate()).thenReturn(1);

    DemoSeedSettings settings =
        DemoSeedSettings.forLoad("ui", 1L, 2, 3, 4, 30, LocalDate.of(2026, 3, 9));
    new DemoSeedParameterInserter(new NamedParameterJdbcTemplate(dataSource)).write(settings);

    verify(connection).prepareStatement(contains("INSERT INTO demo_seed_config"));
    verify(prepared).setString(1, "ui");
    verify(prepared).setObject(eq(2), eq(1L));
    verify(prepared).setObject(eq(3), eq(2));
    verify(prepared).setObject(eq(4), eq(3));
    verify(prepared).setObject(eq(5), eq(4));
    verify(prepared).setObject(eq(6), eq(30));
    verify(prepared).setObject(eq(7), eq(LocalDate.of(2026, 3, 9)));
    verify(prepared).executeUpdate();
  }

  @Test
  void writeFailurePropagates() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    PreparedStatement prepared = mock(PreparedStatement.class);
    when(dataSource.getConnection()).thenReturn(connection);
    when(connection.prepareStatement(contains("INSERT INTO demo_seed_config")))
        .thenReturn(prepared);
    when(prepared.executeUpdate()).thenThrow(new SQLException("constraint"));

    DemoSeedSettings settings =
        DemoSeedSettings.forLoad("ui", 1L, 2, 3, 4, 30, LocalDate.of(2026, 3, 9));
    assertThatThrownBy(() ->
            new DemoSeedParameterInserter(new NamedParameterJdbcTemplate(dataSource))
                .write(settings))
        .isInstanceOf(RuntimeException.class)
        .hasRootCauseInstanceOf(SQLException.class);
  }
}
