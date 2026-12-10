package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.model.GitHubIdentityIssuers;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import com.kholodilin.repogrowth.identity.repository.DemoMockLoginJdbcRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Mock login catalog backed by the mock-only {@code demo_mock_login} table (SQL demo fixtures).
 * There is no second editable YAML source of truth.
 */
@RequiredArgsConstructor(onConstructor_ = @Autowired)
@Service
public final class MockUserCatalog {

  public static final String ISSUER = "mock";

  private final AuthSettings settings;
  private final UserAccountService users;
  private final DemoMockLoginJdbcRepository mockLogins;
  private Map<String, MockUserDefinition> fixed;
  private volatile Map<String, MockUserDefinition> byUsername;

  /** Test seam: fixed in-memory definitions without JDBC. */
  MockUserCatalog(
      AuthSettings settings, UserAccountService users, Map<String, MockUserDefinition> fixed) {
    this.settings = settings;
    this.users = users;
    this.mockLogins = null;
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
    if (!settings.mock()) {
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
            GitHubIdentityIssuers.MOCK,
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
    if (mockLogins == null) {
      return Map.of();
    }
    return mockLogins.loadCatalog();
  }

  private static String blankTo(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }
}
