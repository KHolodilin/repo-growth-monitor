package com.kholodilin.collector.util;

import com.kholodilin.collector.model.github.RepositoryObservation;
import java.util.Objects;

/**
 * Compares REST vs GraphQL repository counters (TZ §7.2 / U23). Distinguishes null watchers from
 * zero; open-issues REST includes PRs while GraphQL open issues may differ intentionally.
 */
public final class RepositoryMetricParity {
  public record Diff(boolean stars, boolean forks, boolean watchers, boolean openIssuesNote) {}

  private RepositoryMetricParity() {}

  public static Diff compare(RepositoryObservation rest, RepositoryObservation graphql) {
    Objects.requireNonNull(rest);
    Objects.requireNonNull(graphql);
    boolean stars = rest.stars() == graphql.stars();
    boolean forks = rest.forks() == graphql.forks();
    boolean watchers =
        Objects.equals(rest.watchers(), graphql.watchers())
            || (rest.watchers() == null && graphql.watchers() == null);
    // Document intentional semantics difference rather than forcing equality.
    boolean openIssuesNote = true;
    return new Diff(stars, forks, watchers, openIssuesNote);
  }

  public static boolean starsForksWatchersMatch(
      RepositoryObservation rest, RepositoryObservation graphql) {
    Diff d = compare(rest, graphql);
    return d.stars() && d.forks() && d.watchers();
  }
}
