package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.MockUserDefinition;
import com.kholodilin.repogrowth.identity.model.MockUserDefinition.LegacyIdentity;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.yaml.snakeyaml.Yaml;

/** Loads mock-user fixtures from YAML for the mock auth catalog. */
final class MockUserYamlLoader {

  private MockUserYamlLoader() {}

  @SuppressWarnings("unchecked")
  static Map<String, MockUserDefinition> load(String usersLocation, ResourceLoader resourceLoader) {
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
        parseUser(item).ifPresent(definition -> result.put(definition.username(), definition));
      }
      return result;
    } catch (IOException ex) {
      throw new IllegalStateException("Could not load mock users from " + usersLocation, ex);
    }
  }

  private static Optional<MockUserDefinition> parseUser(Object item) {
    if (!(item instanceof Map<?, ?> map)) {
      return Optional.empty();
    }
    String username = stringVal(map.get("username"));
    if (username == null || username.isBlank()) {
      return Optional.empty();
    }
    Long githubId = longVal(map.get("githubId"));
    if (githubId == null) {
      githubId = MockUserCatalog.defaultGithubId(username);
    }
    String githubLogin = stringVal(map.get("githubLogin"));
    if (githubLogin == null || githubLogin.isBlank()) {
      githubLogin = username;
    }
    return Optional.of(
        new MockUserDefinition(
            username,
            stringVal(map.get("password")),
            stringVal(map.get("displayName")),
            booleanVal(map.get("enabled"), true),
            githubId,
            githubLogin,
            parseLegacyIdentity(map.get("legacyIdentity"))));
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
