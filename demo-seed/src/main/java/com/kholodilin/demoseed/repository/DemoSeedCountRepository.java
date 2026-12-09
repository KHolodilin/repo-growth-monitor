package com.kholodilin.demoseed.repository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.stereotype.Repository;

/** Counts seeded catalog rows after fixtures load. */
@Repository
public class DemoSeedCountRepository {

  private final DataSource dataSource;

  public DemoSeedCountRepository(DataSource dataSource) {
    this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
  }

  public SeedCounts count() throws SQLException {
    try (Connection connection = dataSource.getConnection()) {
      return count(connection);
    }
  }

  SeedCounts count(Connection connection) throws SQLException {
    try (Statement st = connection.createStatement()) {
      long owners = singleLong(st, "SELECT count(*) FROM github_owner");
      long repos = singleLong(st, "SELECT count(*) FROM repository");
      long logins = singleLong(st, "SELECT count(*) FROM demo_mock_login");
      return new SeedCounts(owners, repos, logins);
    }
  }

  public record SeedCounts(long owners, long repositories, long mockLogins) {}

  private static long singleLong(Statement st, String sql) throws SQLException {
    try (ResultSet rs = st.executeQuery(sql)) {
      if (!rs.next()) {
        throw new SQLException("Expected a count row for: " + sql);
      }
      return rs.getLong(1);
    }
  }
}
