package com.kholodilin.collector.util;

import java.util.Objects;
import java.util.Optional;

/**
 * Conditional GET validators for observation reuse (TZ §7 / U27). A 304 with a cached body reuses
 * it; a 304 without a body forces a fresh GET; page-2 changes invalidate only that page's
 * validator.
 */
public final class ConditionalGetPolicy {
  public record Validators(String etag, String lastModified) {
    public Validators {
      etag = blankToNull(etag);
      lastModified = blankToNull(lastModified);
    }

    public boolean isEmpty() {
      return etag == null && lastModified == null;
    }
  }

  public enum Outcome {
    REUSE_CACHED_BODY,
    MUST_REFETCH,
    APPLY_NEW_BODY
  }

  private ConditionalGetPolicy() {}

  public static Outcome onResponse(
      int status, boolean cachedBodyPresent, Validators responseValidators) {
    Objects.requireNonNull(responseValidators);
    if (status == 304) {
      return cachedBodyPresent ? Outcome.REUSE_CACHED_BODY : Outcome.MUST_REFETCH;
    }
    if (status >= 200 && status < 300) {
      return Outcome.APPLY_NEW_BODY;
    }
    return Outcome.MUST_REFETCH;
  }

  public static Optional<Validators> forRequest(Validators stored) {
    if (stored == null || stored.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(stored);
  }

  /** Page identity is the full path including page query; changing page-2 does not touch page-1. */
  public static String pageKey(String path, Integer page) {
    Objects.requireNonNull(path, "path");
    if (page == null || page <= 1) {
      return path;
    }
    return path + (path.contains("?") ? "&" : "?") + "page=" + page;
  }

  private static String blankToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
