package com.kholodilin.collector.util;

import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.util.Objects;

/**
 * Selects the allowed GitHub source class for an operation before request construction (TZ §5 /
 * U07). Does not expand rights on 401/403/404 or budget exhaustion.
 */
public final class AccessSourcePolicy {
  public enum SourceKind {
    ASSIGNED_CLIENT,
    PUBLIC_BOT,
    ANONYMOUS_REST
  }

  public enum Visibility {
    PUBLIC,
    PRIVATE,
    INTERNAL,
    UNKNOWN
  }

  /** Runtime capabilities used when choosing between bot and anonymous. */
  public record Options(
      boolean publicSourcesEnabled, boolean botConfigured, boolean anonymousEnabled) {
    public Options {
      // compact
    }

    public static Options disabled() {
      return new Options(false, false, false);
    }
  }

  private AccessSourcePolicy() {}

  /**
   * Preferred source for the operation. When public sources are off or visibility is not confirmed
   * PUBLIC, always returns the assigned client. Prefers a configured public bot over anonymous.
   */
  public static SourceKind select(TaskType type, Visibility visibility, Options options) {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(visibility, "visibility");
    Objects.requireNonNull(options, "options");
    if (!options.publicSourcesEnabled() || visibility != Visibility.PUBLIC) {
      return SourceKind.ASSIGNED_CLIENT;
    }
    return selectForPublic(type, visibility, options);
  }

  private static SourceKind selectForPublic(TaskType type, Visibility visibility, Options options) {
    if (requiresAssignedClient(type)) {
      return SourceKind.ASSIGNED_CLIENT;
    }
    if (options.botConfigured()) {
      return SourceKind.PUBLIC_BOT;
    }
    if (options.anonymousEnabled() && allowsAnonymous(type, visibility)) {
      return SourceKind.ANONYMOUS_REST;
    }
    return SourceKind.ASSIGNED_CLIENT;
  }

  private static boolean requiresAssignedClient(TaskType type) {
    return type == TaskType.TRAFFIC
        || type == TaskType.REFERRERS
        || type == TaskType.POPULAR_PATHS
        || type == TaskType.DISCOVER_REPOSITORIES
        || type == TaskType.CHECK_GITHUB_ACCESS;
  }

  /**
   * @param publicSourcesEnabled when false, only the assigned client context is allowed
   * @deprecated prefer {@link #select(TaskType, Visibility, Options)}
   */
  public static SourceKind resolve(
      TaskType type, Visibility visibility, boolean publicSourcesEnabled) {
    return select(type, visibility, new Options(publicSourcesEnabled, publicSourcesEnabled, false));
  }

  /**
   * Anonymous REST is allowed for confirmed-public stats/languages/search/topics. Never for
   * GraphQL, traffic, discovery or access checks.
   */
  public static boolean allowsAnonymous(TaskType type, Visibility visibility) {
    if (visibility != Visibility.PUBLIC) {
      return false;
    }
    return type == TaskType.STATS
        || type == TaskType.LANGUAGES
        || type == TaskType.SEARCH_QUERY
        || type == TaskType.TOPIC_WATCH
        || type == TaskType.GROWTH_EVENTS;
  }
}
