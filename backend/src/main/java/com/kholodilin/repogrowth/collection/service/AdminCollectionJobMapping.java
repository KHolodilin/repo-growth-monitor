package com.kholodilin.repogrowth.collection.service;

import java.util.Set;

/** Maps orchestration task rows onto the admin progress overlay vocabulary. */
final class AdminCollectionJobMapping {
  private static final Set<String> PLANNED = Set.of("READY", "ACCEPTED", "RETRY");

  private AdminCollectionJobMapping() {}

  static String jobType(String taskType) {
    return "STATS".equals(taskType) ? "REPOSITORY_STATS" : taskType;
  }

  static String status(String taskState) {
    if ("SUCCEEDED".equals(taskState)) {
      return "SUCCESS";
    }
    if (PLANNED.contains(taskState)) {
      return "PLANNED";
    }
    return taskState;
  }

  static boolean succeeded(String taskState) {
    return "SUCCEEDED".equals(taskState);
  }
}
