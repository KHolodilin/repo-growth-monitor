package com.kholodilin.collector.util;

import java.util.Locale;
import java.util.Objects;

/**
 * Canonical shared-budget subject keys (TZ §6.1 / U10). Unknown identities must not mint a full
 * independent budget.
 */
public final class QuotaIdentityPolicy {
  public static final String UNCLASSIFIED = "github:unclassified";

  public enum PrincipalKind {
    USER,
    BOT,
    INSTALLATION,
    ANONYMOUS,
    UNKNOWN
  }

  private QuotaIdentityPolicy() {}

  public static String forUser(long githubUserId) {
    requirePositive(githubUserId);
    return "github:user:" + githubUserId;
  }

  public static String forBot(long githubUserId) {
    return forUser(githubUserId);
  }

  public static String forInstallation(long installationId) {
    requirePositive(installationId);
    return "github:installation:" + installationId;
  }

  public static String forAnonymousEgress(String egressGroup) {
    Objects.requireNonNull(egressGroup, "egressGroup");
    String normalized = egressGroup.trim().toLowerCase(Locale.ROOT);
    if (normalized.isEmpty() || !normalized.matches("[a-z0-9._:-]{1,64}")) {
      throw new IllegalArgumentException("Invalid anonymous egress group");
    }
    return "github:anonymous:" + normalized;
  }

  public static PrincipalKind kindOf(String identity) {
    if (identity == null || identity.isBlank() || UNCLASSIFIED.equals(identity)) {
      return PrincipalKind.UNKNOWN;
    }
    if (identity.startsWith("github:installation:")) {
      return PrincipalKind.INSTALLATION;
    }
    if (identity.startsWith("github:anonymous:")) {
      return PrincipalKind.ANONYMOUS;
    }
    if (identity.startsWith("github:user:")) {
      return PrincipalKind.USER;
    }
    return PrincipalKind.UNKNOWN;
  }

  /**
   * New sends must not invent a budget under unclassified. Verified legacy vault keys that are not
   * yet rewritten to the canonical {@code github:user|installation|anonymous:*} form may still
   * share a durable budget; blank / unclassified may not.
   */
  public static boolean allowsIndependentBudget(String identity) {
    return identity != null && !identity.isBlank() && !UNCLASSIFIED.equals(identity);
  }

  private static void requirePositive(long id) {
    if (id <= 0) {
      throw new IllegalArgumentException("GitHub principal id must be positive");
    }
  }
}
