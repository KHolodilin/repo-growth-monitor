package com.kholodilin.collector.util;

import java.util.Objects;

/**
 * Access-scope + visibility generation for shared reads (TZ §5 / U08–U09). A public→private flip
 * must invalidate prior public generations.
 */
public final class VisibilityGeneration {
  public record Scope(
      String host,
      String targetId,
      String accessScope,
      String rightsVersion,
      long visibilityGeneration) {
    public Scope {
      Objects.requireNonNull(host);
      Objects.requireNonNull(targetId);
      Objects.requireNonNull(accessScope);
      Objects.requireNonNull(rightsVersion);
      if (visibilityGeneration < 0) {
        throw new IllegalArgumentException("visibilityGeneration must not be negative");
      }
    }
  }

  private VisibilityGeneration() {}

  public static Scope publicScope(
      String host, String targetId, String rightsVersion, long generation) {
    return new Scope(host, targetId, "public", rightsVersion, generation);
  }

  public static Scope privateScope(
      String host, String targetId, String clientKey, String rightsVersion, long generation) {
    Objects.requireNonNull(clientKey, "clientKey");
    return new Scope(host, targetId, "private:" + clientKey, rightsVersion, generation);
  }

  public static boolean canPublish(Scope stored, Scope current) {
    Objects.requireNonNull(stored);
    Objects.requireNonNull(current);
    if (!stored.host().equals(current.host()) || !stored.targetId().equals(current.targetId())) {
      return false;
    }
    if (!stored.accessScope().equals(current.accessScope())) {
      return false;
    }
    if (!stored.rightsVersion().equals(current.rightsVersion())) {
      return false;
    }
    return stored.visibilityGeneration() == current.visibilityGeneration();
  }

  /** Public payload is never reusable after a private transition at a newer generation. */
  public static boolean publicPayloadStillValid(Scope storedPublic, Scope current) {
    if (current.accessScope().startsWith("private:")) {
      return false;
    }
    return canPublish(storedPublic, current);
  }
}
