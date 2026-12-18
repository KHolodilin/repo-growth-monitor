package com.kholodilin.repogrowth.collection.model;

/** Active collection task row for admin dashboard progress overlays. */
public record AdminCollectionTask(long repositoryId, String taskType, String state, String reason) {
  public AdminCollectionTask(long repositoryId, String taskType, String state) {
    this(repositoryId, taskType, state, null);
  }
}
