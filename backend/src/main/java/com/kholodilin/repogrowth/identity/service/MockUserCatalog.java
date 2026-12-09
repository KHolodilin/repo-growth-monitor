package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import com.kholodilin.repogrowth.identity.security.OidcLoginSuccessHandler;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Mock login catalog backed by the mock-only {@code demo_mock_login} table (SQL demo fixtures).
 * There is no second editable YAML source of truth.
 */
@Component
public final class MockUserCatalog {

  public static final String ISSUER = "mock";

  private final UserAccountService users;
  private final boolean mockEnabled;
  private final JdbcClient jdbc;
  private final Map<String, MockUserDefinition> fixed;
  private volatile Map<String, MockUserDefinition> byUsername;

  @Autowired
  public MockUserCatalog(AuthSettings settings, UserAccountService users, JdbcClient jdbc) {
    this.users = users;
    this.mockEnabled = settings.mock();
    this.jdbc = jdbc;
    this.fixed = null;
  }

  /** Test seam: fixed in-memory definitions without JDBC. */
  MockUserCatalog(
      AuthSettings settings, UserAccountService users, Map<String, MockUserDefinition> fixed) {
    this.users = users;
    this.mockEnabled = settings.mock();
    this.jdbc = null;
    this.fixed = Map.copyOf(fixed);
    this.byUsername = this.fixed;
  }

  public Optional<MockUserDefinition> find(String username) {
    if (username == null) {
      return Optional.empty();
    }
    return Optional.ofNullable(catalog().get(username));
  }

  public List<MockUserDefinition> all() {
    return List.copyOf(catalog().values());
  }

  /** Drop cached rows so the next read picks up a freshly seeded {@code demo_mock_login}. */
  public void reload() {
    if (fixed != null) {
      return;
    }
    byUsername = null;
  }

  public void syncMissingUsers() {
    if (!mockEnabled) {
      return;
    }
    for (MockUserDefinition definition : catalog().values()) {
      LegacyIdentity legacy = definition.legacyIdentity();
      if (legacy == null) {
        // newcomer-style fixtures stay account-less until first GitHub login.
        continue;
      }
      String issuer = blankTo(legacy.issuer(), ISSUER);
      String subject = blankTo(legacy.subject(), definition.username());
      AppUser user = users.ensureMockUser(issuer, subject, definition.displayName());
      if (definition.githubId() != null) {
        String githubSubject = String.valueOf(definition.githubId());
        users.linkExternalIdentity(
            user.id(),
            OidcLoginSuccessHandler.GITHUB_MOCK_ISSUER,
            githubSubject,
            definition.githubId(),
            blankTo(definition.githubLogin(), definition.username()));
      }
    }
  }

  public AppUser requireSynced(String username) {
    MockUserDefinition definition =
        find(username).orElseThrow(() -> new IllegalArgumentException("Unknown mock user"));
    LegacyIdentity legacy = definition.legacyIdentity();
    if (legacy == null) {
      return users.ensureMockUser(ISSUER, definition.username(), definition.displayName());
    }
    String issuer = blankTo(legacy.issuer(), ISSUER);
    String subject = blankTo(legacy.subject(), definition.username());
    return users.ensureMockUser(issuer, subject, definition.displayName());
  }

  /** Stable positive id in the 99_000_000 range when a definition omits githubId. */
  static long defaultGithubId(String username) {
    long unsigned = Integer.toUnsignedLong(username.hashCode());
    return 99_000_000L + (unsigned % 1_000_000L);
  }

  private Map<String, MockUserDefinition> catalog() {
    Map<String, MockUserDefinition> local = byUsername;
    if (local != null) {
      return local;
    }
    synchronized (this) {
      local = byUsername;
      if (local != null) {
        return local;
      }
      local = loadFromDb();
      byUsername = local;
      return local;
    }
  }

  private Map<String, MockUserDefinition> loadFromDb() {
    if (jdbc == null) {
      return Map.of();
    }
    try {
      List<MockUserDefinition> rows =
          jdbc.sql(
                  """
                  SELECT username, password, display_name, enabled, github_id, github_login,
                         legacy_issuer, legacy_subject, sync_on_boot
                  FROM demo_mock_login
                  ORDER BY username
                  """)
              .query((rs, ignored) -> {
                String issuer = rs.getString("legacy_issuer");
                String subject = rs.getString("legacy_subject");
                LegacyIdentity legacy =
                    (issuer == null || issuer.isBlank()) && (subject == null || subject.isBlank())
                        ? null
                        : new LegacyIdentity(issuer, subject);
                // sync_on_boot=false ⇒ treat as newcomer (no legacy identity for sync)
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
              })
              .list();
      Map<String, MockUserDefinition> map = new LinkedHashMap<>();
      for (MockUserDefinition definition : rows) {
        map.put(definition.username(), definition);
      }
      return map;
    } catch (RuntimeException ex) {
      if (isMissingDemoMockLoginTable(ex)) {
        // Table absent until demo seed / test bootstrap — empty catalog.
        return Map.of();
      }
      throw ex;
    }
  }

  /** Empty catalog only when the mock-only table is undefined; other SQL errors propagate. */
  static boolean isMissingDemoMockLoginTable(Throwable ex) {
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

  private static String blankTo(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }
}
