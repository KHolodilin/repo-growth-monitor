package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.github.SearchObservation;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Cross-collector coalescing for one public search or topic page. Private scopes stay on the
 * in-process registry and must not use this store.
 */
@FunctionalInterface
public interface PublicSearchShare {
  SearchObservation load(String origin, String observationKey, Supplier<SearchObservation> fetch);

  /** No shared store: the caller performs the HTTP itself. */
  static PublicSearchShare direct() {
    return (origin, observationKey, fetch) -> {
      Objects.requireNonNull(origin, "origin");
      Objects.requireNonNull(observationKey, "observationKey");
      return fetch.get();
    };
  }
}
