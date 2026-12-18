package com.kholodilin.repogrowth.common.util;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.RankedRepository;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import java.util.ArrayList;
import java.util.List;

/** Shared publish filters for SEARCH_QUERY and TOPIC_WATCH snapshot ranks. */
public final class PublicRankPublication {
  private PublicRankPublication() {}

  /** Public jobs persist only hits whose visibility was verified. */
  public static List<RankedRepository> publishableRankings(JobRequest job, Snapshot snapshot) {
    if (!job.parameters().publicOnly()) {
      return snapshot.rankings();
    }
    List<RankedRepository> verified = new ArrayList<>();
    for (RankedRepository item : snapshot.rankings()) {
      if (item.knownPublic()) {
        verified.add(item);
      }
    }
    return verified;
  }

  public static boolean publicScope(
      JobRequest job, Snapshot snapshot, List<RankedRepository> published) {
    return job.parameters().publicOnly()
        && Boolean.TRUE.equals(snapshot.publicScopeVerified())
        && published.size() == snapshot.rankings().size();
  }

  public static Integer trackedAfterFilter(Snapshot snapshot, List<RankedRepository> published) {
    if (snapshot.trackedPosition() == null) {
      return null;
    }
    if (published.size() != snapshot.rankings().size()) {
      return null;
    }
    return snapshot.trackedPosition();
  }
}
