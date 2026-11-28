package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.AuthSettings;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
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
      users.ensureMockUser(ISSUER, definition.username(), definition.displayName());
    }
  }

  public AppUser requireSynced(String username) {
    MockUserDefinition definition =
        find(username).orElseThrow(() -> new IllegalArgumentException("Unknown mock user"));
    return users.ensureMockUser(ISSUER, definition.username(), definition.displayName());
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
        result.put(
            username,
            new MockUserDefinition(
                username,
                stringVal(map.get("password")),
                stringVal(map.get("displayName")),
                booleanVal(map.get("enabled"), true)));
      }
      return result;
    } catch (IOException ex) {
      throw new IllegalStateException("Could not load mock users from " + usersLocation, ex);
    }
  }

  private static String stringVal(Object value) {
    return value == null ? null : String.valueOf(value);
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
