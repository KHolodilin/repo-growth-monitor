package com.kholodilin.collector.util;

import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.util.Objects;

/**
 * Shared search/topic observation identity (TZ §7.3). Tracked repository id is intentionally
 * excluded — position is computed per consumer after the shared page load.
 */
public final class SearchObservationKey {
  private SearchObservationKey() {}

  public static String of(String host, String accessScope, JobRequest job) {
    Objects.requireNonNull(host, "host");
    Objects.requireNonNull(accessScope, "accessScope");
    Objects.requireNonNull(job, "job");
    Parameters p = job.parameters();
    TaskType type = job.type();
    String query =
        type == TaskType.TOPIC_WATCH ? "topic:" + nullToEmpty(p.topic()) : nullToEmpty(p.query());
    return String.join(
        "|",
        host,
        accessScope,
        type.name(),
        query,
        nullToEmpty(p.language()),
        nullToEmpty(p.sort()),
        nullToEmpty(p.order()),
        Integer.toString(p.resultLimit() == null ? 50 : p.resultLimit()),
        Boolean.toString(p.publicOnly()),
        "v1");
  }

  private static String nullToEmpty(String value) {
    return value == null ? "" : value;
  }
}
