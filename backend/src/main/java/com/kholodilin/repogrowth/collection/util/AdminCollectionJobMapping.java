package com.kholodilin.repogrowth.collection.util;

import java.util.Set;

/** Maps orchestration task rows onto the admin progress overlay vocabulary. */
public final class AdminCollectionJobMapping {
  private static final Set<String> PLANNED = Set.of("READY", "ACCEPTED", "RETRY");

  private AdminCollectionJobMapping() {}

  public static String jobType(String taskType) {
    return "STATS".equals(taskType) ? "REPOSITORY_STATS" : taskType;
  }

  public static String status(String taskState) {
    if ("SUCCEEDED".equals(taskState)) {
      return "SUCCESS";
    }
    if ("READY".equals(taskState)) {
      return "WAITING";
    }
    if (PLANNED.contains(taskState)) {
      return "PLANNED";
    }
    return taskState;
  }

  public static boolean succeeded(String taskState) {
    return "SUCCEEDED".equals(taskState);
  }
}
