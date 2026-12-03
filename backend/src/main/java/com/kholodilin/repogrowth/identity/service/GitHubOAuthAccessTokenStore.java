package com.kholodilin.repogrowth.identity.service;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "auth.provider", havingValue = "github")
@ConditionalOnProperty(name = "auth.github.mode", havingValue = "mock")
public final class GitHubOAuthAccessTokenStore {

  public record GitHubEmulatorUser(long id, String login, String name, String type) {}

  private final ConcurrentHashMap<String, GitHubEmulatorUser> tokens = new ConcurrentHashMap<>();

  public String issue(long githubId, String login, String displayName) {
    String accessToken = "gho_" + UUID.randomUUID().toString().replace("-", "");
    tokens.put(accessToken, new GitHubEmulatorUser(githubId, login, displayName, "User"));
    return accessToken;
  }

  public Optional<GitHubEmulatorUser> find(String accessToken) {
    if (accessToken == null || accessToken.isBlank()) {
      return Optional.empty();
    }
    return Optional.ofNullable(tokens.get(accessToken));
  }
}
