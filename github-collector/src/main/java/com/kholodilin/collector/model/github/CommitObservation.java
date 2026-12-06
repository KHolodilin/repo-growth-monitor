package com.kholodilin.collector.model.github;

import java.time.Instant;
import java.util.List;

/** Latest-commit list observation; {@link #committedAt} is the newest committer/author date. */
public record CommitObservation(boolean present, Instant committedAt, List<Instant> committedAts) {
  public CommitObservation {
    committedAts = committedAts == null ? List.of() : List.copyOf(committedAts);
  }

  public static CommitObservation absent() {
    return new CommitObservation(false, null, List.of());
  }
}
