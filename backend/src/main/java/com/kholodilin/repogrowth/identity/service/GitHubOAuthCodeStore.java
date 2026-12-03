package com.kholodilin.repogrowth.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "auth.provider", havingValue = "github")
@ConditionalOnProperty(name = "auth.github.mode", havingValue = "mock")
public final class GitHubOAuthCodeStore {

  public record IssuedCode(
      String code,
      String clientId,
      String redirectUri,
      long githubId,
      String login,
      String displayName,
      String codeChallenge,
      String codeChallengeMethod,
      Instant expiresAt) {}

  private final ConcurrentHashMap<String, IssuedCode> codes = new ConcurrentHashMap<>();
  private final Clock clock;
  private final Duration ttl;

  @Autowired
  public GitHubOAuthCodeStore(Clock clock) {
    this(clock, Duration.ofMinutes(10));
  }

  /** For unit tests that need a custom TTL; Spring uses the {@code Clock}-only constructor. */
  public GitHubOAuthCodeStore(Clock clock, Duration ttl) {
    this.clock = clock;
    this.ttl = ttl;
  }

  public String issue(
      String clientId,
      String redirectUri,
      long githubId,
      String login,
      String displayName,
      String codeChallenge,
      String codeChallengeMethod) {
    String code = UUID.randomUUID().toString().replace("-", "");
    IssuedCode issued =
        new IssuedCode(
            code,
            clientId,
            redirectUri,
            githubId,
            login,
            displayName,
            codeChallenge,
            codeChallengeMethod,
            clock.instant().plus(ttl));
    codes.put(code, issued);
    return code;
  }

  public Optional<IssuedCode> consume(String code) {
    if (code == null || code.isBlank()) {
      return Optional.empty();
    }
    IssuedCode issued = codes.remove(code);
    if (issued == null) {
      return Optional.empty();
    }
    if (issued.expiresAt().isBefore(clock.instant())) {
      return Optional.empty();
    }
    return Optional.of(issued);
  }
}
