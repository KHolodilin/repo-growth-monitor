package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.model.SeedCounts;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DemoSeedCountRepositoryTest {

  private DataSource dataSource;
  private Connection connection;
  private DemoSeedCountRepository counts;

  @BeforeEach
  void setUp() throws Exception {
    dataSource = mock(DataSource.class);
    connection = mock(Connection.class);
    when(dataSource.getConnection()).thenReturn(connection);
    counts = new DemoSeedCountRepository(dataSource);
  }

  @Test
  void countReadsThreeTables() throws Exception {
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    ResultSet owners = mock(ResultSet.class);
    ResultSet repos = mock(ResultSet.class);
    ResultSet logins = mock(ResultSet.class);
    when(statement.executeQuery(anyString())).thenReturn(owners, repos, logins);
    when(owners.next()).thenReturn(true);
    when(repos.next()).thenReturn(true);
    when(logins.next()).thenReturn(true);
    when(owners.getLong(1)).thenReturn(34L);
    when(repos.getLong(1)).thenReturn(71L);
    when(logins.getLong(1)).thenReturn(5L);

    SeedCounts counted = counts.count();
    assertThat(counted.owners()).isEqualTo(34L);
    assertThat(counted.repositories()).isEqualTo(71L);
    assertThat(counted.mockLogins()).isEqualTo(5L);
    assertThat(counted.toString())
        .isEqualTo("SeedCounts(owners=34, repositories=71, mockLogins=5)");
  }

  @Test
  void countFailsWhenQueryReturnsNoRow() throws Exception {
    Statement statement = mock(Statement.class);
    ResultSet empty = mock(ResultSet.class);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(empty);
    when(empty.next()).thenReturn(false);

    assertThatThrownBy(() -> counts.count())
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Expected a count row");
  }
}
