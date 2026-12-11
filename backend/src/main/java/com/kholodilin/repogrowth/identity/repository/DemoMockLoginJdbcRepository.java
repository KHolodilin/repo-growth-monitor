package com.kholodilin.repogrowth.identity.repository;

import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL access for the mock-only {@code demo_mock_login} table. */
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@Repository
public class DemoMockLoginJdbcRepository implements MockUserCatalogSource {
  private final JdbcClient jdbc;

  @Override
  public Map<String, MockUserDefinition> loadCatalog() {
    try {
      List<MockUserDefinition> rows =
          jdbc.sql(
                  """
                  SELECT username, password, display_name, enabled, github_id, github_login,
                         legacy_issuer, legacy_subject, sync_on_boot
                  FROM demo_mock_login
                  ORDER BY username
                  """)
              .query((rs, ignored) -> mapRow(rs))
              .list();
      Map<String, MockUserDefinition> map = new LinkedHashMap<>();
      for (MockUserDefinition definition : rows) {
        map.put(definition.username(), definition);
      }
      return map;
    } catch (RuntimeException ex) {
      if (isMissingDemoMockLoginTable(ex)) {
        return Map.of();
      }
      throw ex;
    }
  }

  private static MockUserDefinition mapRow(java.sql.ResultSet rs) throws SQLException {
    String issuer = rs.getString("legacy_issuer");
    String subject = rs.getString("legacy_subject");
    LegacyIdentity legacy =
        (issuer == null || issuer.isBlank()) && (subject == null || subject.isBlank())
            ? null
            : new LegacyIdentity(issuer, subject);
    if (!rs.getBoolean("sync_on_boot")) {
      legacy = null;
    }
    return new MockUserDefinition(
        rs.getString("username"),
        rs.getString("password"),
        rs.getString("display_name"),
        rs.getBoolean("enabled"),
        rs.getLong("github_id"),
        rs.getString("github_login"),
        legacy);
  }

  /** Empty catalog only when the mock-only table is undefined; other SQL errors propagate. */
  public static boolean isMissingDemoMockLoginTable(Throwable ex) {
    for (Throwable cursor = ex; cursor != null; cursor = cursor.getCause()) {
      if (cursor instanceof SQLException sql && "42P01".equals(sql.getSQLState())) {
        return true;
      }
      String message = cursor.getMessage();
      if (message == null) {
        continue;
      }
      String lower = message.toLowerCase(Locale.ROOT);
      if (lower.contains("demo_mock_login")
          && (lower.contains("does not exist")
              || lower.contains("не существует")
              || lower.contains("undefined table"))) {
        return true;
      }
    }
    return false;
  }
}
