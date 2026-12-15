package com.kholodilin.collector.util;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.util.AccessSourcePolicy.SourceKind;
import com.kholodilin.collector.util.AccessSourcePolicy.Visibility;
import java.util.Objects;

/**
 * Enforces TZ §5 source selection before request construction. Traffic / discovery / access checks
 * never fall back to a public bot or anonymous REST.
 */
public final class AccessSourceGuard {
  private AccessSourceGuard() {}

  public static void assertAllowed(
      JobRequest job, Visibility visibility, SourceKind chosen, boolean publicSourcesEnabled) {
    Objects.requireNonNull(job, "job");
    Objects.requireNonNull(visibility, "visibility");
    Objects.requireNonNull(chosen, "chosen");
    TaskType type = job.type();
    SourceKind allowed = AccessSourcePolicy.resolve(type, visibility, publicSourcesEnabled);
    rejectAnonymousIfDisallowed(type, visibility, chosen);
    rejectPublicBotIfDisallowed(type, visibility, chosen, allowed);
    rejectRestrictedWithoutAssigned(type, chosen);
  }

  private static void rejectAnonymousIfDisallowed(
      TaskType type, Visibility visibility, SourceKind chosen) {
    if (chosen == SourceKind.ANONYMOUS_REST
        && !AccessSourcePolicy.allowsAnonymous(type, visibility)) {
      throw new IllegalStateException("Anonymous REST is not allowed for " + type);
    }
  }

  private static void rejectPublicBotIfDisallowed(
      TaskType type, Visibility visibility, SourceKind chosen, SourceKind allowed) {
    if (chosen == SourceKind.PUBLIC_BOT && allowed == SourceKind.ASSIGNED_CLIENT) {
      throw new IllegalStateException("Public bot is not allowed for " + type + "/" + visibility);
    }
  }

  private static void rejectRestrictedWithoutAssigned(TaskType type, SourceKind chosen) {
    if (requiresAssignedClient(type) && chosen != SourceKind.ASSIGNED_CLIENT) {
      throw new IllegalStateException("Restricted operation requires assigned client source");
    }
  }

  private static boolean requiresAssignedClient(TaskType type) {
    return type == TaskType.TRAFFIC
        || type == TaskType.REFERRERS
        || type == TaskType.POPULAR_PATHS
        || type == TaskType.DISCOVER_REPOSITORIES
        || type == TaskType.CHECK_GITHUB_ACCESS;
  }
}
