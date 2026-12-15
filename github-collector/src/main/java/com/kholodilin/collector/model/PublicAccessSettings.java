package com.kholodilin.collector.model;

import java.util.Objects;

/**
 * Explicit public-source policy (TZ §5). Disabled by default — operators must enable bot and/or
 * anonymous REST and supply verified quota identities.
 */
public record PublicAccessSettings(
    boolean enabled,
    String botToken,
    String botQuotaIdentity,
    boolean anonymousEnabled,
    String anonymousEgressGroup) {
  public PublicAccessSettings {
    botToken = blankToNull(botToken);
    botQuotaIdentity = blankToNull(botQuotaIdentity);
    anonymousEgressGroup =
        anonymousEgressGroup == null || anonymousEgressGroup.isBlank()
            ? "default"
            : anonymousEgressGroup.trim();
    if (enabled && botToken != null && botQuotaIdentity == null) {
      throw new IllegalArgumentException("Public bot token requires botQuotaIdentity");
    }
  }

  public static PublicAccessSettings disabled() {
    return new PublicAccessSettings(false, null, null, false, "default");
  }

  public boolean botConfigured() {
    return botToken != null && botQuotaIdentity != null;
  }

  public boolean anonymousConfigured() {
    return anonymousEnabled;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }

  public String requireBotToken() {
    return Objects.requireNonNull(botToken, "botToken");
  }

  public String requireBotQuotaIdentity() {
    return Objects.requireNonNull(botQuotaIdentity, "botQuotaIdentity");
  }
}
