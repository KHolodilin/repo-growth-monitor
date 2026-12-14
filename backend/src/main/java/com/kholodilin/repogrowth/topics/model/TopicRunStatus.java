package com.kholodilin.repogrowth.topics.model;

/**
 * Lifecycle of a topic-watch run. Values match the shared DB status strings historically shared
 * with search runs; topics own the type so they do not import search.
 */
public enum TopicRunStatus {
  READY,
  RUNNING,
  RETRY,
  SUCCESS,
  FAILED,
  /**
   * A day that ended without the planner ever queuing the watch. The row exists to tell a gap in
   * collection apart from a repository that fell out of the results.
   */
  MISSED
}
