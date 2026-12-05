package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import com.kholodilin.repogrowth.identity.security.OidcLoginSuccessHandler;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

@Component
public final class MockUserCatalog {

  public static final String ISSUER = "mock";

  private final Map<String, MockUserDefinition> byUsername;
  private final UserAccountService users;
  private final boolean mockEnabled;

  public MockUserCatalog(
      AuthSettings settings, UserAccountService users, ResourceLoader resourceLoader) {
    this.users = users;
    this.mockEnabled = settings.mock();
    this.byUsername = MockUserYamlLoader.load(settings.mockUsersLocation(), resourceLoader);
  }

  public Optional<MockUserDefinition> find(String username) {
    if (username == null) {
      return Optional.empty();
    }
    return Optional.ofNullable(byUsername.get(username));
  }

  public List<MockUserDefinition> all() {
    return List.copyOf(byUsername.values());
  }

  public void syncMissingUsers() {
    if (!mockEnabled) {
      return;
    }
    for (MockUserDefinition definition : byUsername.values()) {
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

  /** Stable positive id in the 99_000_000 range when YAML omits githubId. */
  static long defaultGithubId(String username) {
    long unsigned = Integer.toUnsignedLong(username.hashCode());
    return 99_000_000L + (unsigned % 1_000_000L);
  }

  private static String blankTo(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }
}
