package com.kholodilin.collector.model;

/**
 * Independent execution lanes for accepted jobs. Queues hold references into one job registry; a
 * worker may claim only from its lane.
 */
public enum WorkQueue {
  /** STATS, LANGUAGES, fast metadata. */
  METRICS,
  /** TRAFFIC, REFERRERS, POPULAR_PATHS. */
  TRAFFIC,
  /** SEARCH_QUERY, TOPIC_WATCH. */
  SEARCH,
  /** GROWTH_EVENTS, DISCOVER_REPOSITORIES, long pagination. */
  HEAVY,
  /** CHECK_GITHUB_ACCESS and other service calls that must not wait behind mass Collect. */
  SERVICE
}
