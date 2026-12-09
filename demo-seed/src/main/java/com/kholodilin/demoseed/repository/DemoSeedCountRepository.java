package com.kholodilin.demoseed.repository;

import com.kholodilin.demoseed.model.SeedCounts;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** Counts seeded catalog rows after fixtures load. */
@Repository
@RequiredArgsConstructor
public class DemoSeedCountRepository {

  @NonNull private final DataSource dataSource;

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
      return SeedCounts.builder()
          .owners(owners)
          .repositories(repos)
          .mockLogins(logins)
          .build();
    }
  }

  private static long singleLong(Statement st, String sql) throws SQLException {
    try (ResultSet rs = st.executeQuery(sql)) {
      if (!rs.next()) {
        throw new SQLException("Expected a count row for: " + sql);
      }
      return rs.getLong(1);
    }
  }
}
