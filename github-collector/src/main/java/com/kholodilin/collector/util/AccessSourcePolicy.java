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

  private AccessSourcePolicy() {}

  /**
   * @param publicSourcesEnabled when false, only the assigned client context is allowed
   */
  public static SourceKind resolve(
      TaskType type, Visibility visibility, boolean publicSourcesEnabled) {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(visibility, "visibility");
    return switch (type) {
      case TRAFFIC, REFERRERS, POPULAR_PATHS, DISCOVER_REPOSITORIES, CHECK_GITHUB_ACCESS ->
          SourceKind.ASSIGNED_CLIENT;
      case SEARCH_QUERY, TOPIC_WATCH ->
          publicSourcesEnabled && visibility == Visibility.PUBLIC
              ? SourceKind.PUBLIC_BOT
              : SourceKind.ASSIGNED_CLIENT;
      case STATS, LANGUAGES, GROWTH_EVENTS -> {
        if (!publicSourcesEnabled || visibility != Visibility.PUBLIC) {
          yield SourceKind.ASSIGNED_CLIENT;
        }
        yield SourceKind.PUBLIC_BOT;
      }
    };
  }

  /** Anonymous REST is never allowed for GraphQL, traffic, discovery or access checks. */
  public static boolean allowsAnonymous(TaskType type, Visibility visibility) {
    if (visibility != Visibility.PUBLIC) {
      return false;
    }
    return type == TaskType.STATS || type == TaskType.LANGUAGES;
  }
}
