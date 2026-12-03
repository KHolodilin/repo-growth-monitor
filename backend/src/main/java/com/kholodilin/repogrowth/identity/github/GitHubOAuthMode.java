package com.kholodilin.repogrowth.identity.github;

import java.util.Locale;

public enum GitHubOAuthMode {
  MOCK,
  LIVE;

  public static GitHubOAuthMode parse(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalStateException("AUTH_GITHUB_MODE is required (mock|live)");
    }
    String normalized = raw.trim().toLowerCase(Locale.ROOT);
    return switch (normalized) {
      case "mock" -> MOCK;
      case "live" -> LIVE;
      default ->
          throw new IllegalStateException(
              "Unknown AUTH_GITHUB_MODE '" + raw + "'. Expected mock|live");
    };
  }
}
