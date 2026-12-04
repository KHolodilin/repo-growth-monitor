package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import com.kholodilin.repogrowth.identity.security.OidcLoginSuccessHandler;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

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
    this.byUsername = load(settings.mockUsersLocation(), resourceLoader);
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

  @SuppressWarnings("unchecked")
  private static Map<String, MockUserDefinition> load(
      String usersLocation, ResourceLoader resourceLoader) {
    Resource resource = resourceLoader.getResource(usersLocation);
    try (InputStream in = resource.getInputStream()) {
      Yaml yaml = new Yaml();
      Map<String, Object> root = yaml.load(in);
      Map<String, MockUserDefinition> result = new LinkedHashMap<>();
      if (root == null) {
        return result;
      }
      Object rawUsers = root.get("users");
      if (!(rawUsers instanceof List<?> list)) {
        return result;
      }
      for (Object item : list) {
        if (!(item instanceof Map<?, ?> map)) {
          continue;
        }
        String username = stringVal(map.get("username"));
        if (username == null || username.isBlank()) {
          continue;
        }
        Long githubId = longVal(map.get("githubId"));
        if (githubId == null) {
          githubId = defaultGithubId(username);
        }
        String githubLogin = stringVal(map.get("githubLogin"));
        if (githubLogin == null || githubLogin.isBlank()) {
          githubLogin = username;
        }
        result.put(
            username,
            new MockUserDefinition(
                username,
                stringVal(map.get("password")),
                stringVal(map.get("displayName")),
                booleanVal(map.get("enabled"), true),
                githubId,
                githubLogin,
                parseLegacyIdentity(map.get("legacyIdentity"))));
      }
      return result;
    } catch (IOException ex) {
      throw new IllegalStateException("Could not load mock users from " + usersLocation, ex);
    }
  }

  @SuppressWarnings("unchecked")
  private static LegacyIdentity parseLegacyIdentity(Object raw) {
    if (!(raw instanceof Map<?, ?> map)) {
      return null;
    }
    String issuer = stringVal(map.get("issuer"));
    String subject = stringVal(map.get("subject"));
    if ((issuer == null || issuer.isBlank()) && (subject == null || subject.isBlank())) {
      return null;
    }
    return new LegacyIdentity(issuer, subject);
  }

  /** Stable positive id in the 99_000_000 range when YAML omits githubId. */
  static long defaultGithubId(String username) {
    long unsigned = Integer.toUnsignedLong(username.hashCode());
    return 99_000_000L + (unsigned % 1_000_000L);
  }

  private static String blankTo(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }

  private static String stringVal(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  private static Long longVal(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof Number number) {
      return number.longValue();
    }
    String text = String.valueOf(value).trim();
    if (text.isEmpty()) {
      return null;
    }
    return Long.parseLong(text);
  }

  private static boolean booleanVal(Object value, boolean defaultValue) {
    if (value == null) {
      return defaultValue;
    }
    if (value instanceof Boolean bool) {
      return bool;
    }
    return Boolean.parseBoolean(String.valueOf(value));
  }
}
