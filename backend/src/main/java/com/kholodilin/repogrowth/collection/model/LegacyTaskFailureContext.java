package com.kholodilin.repogrowth.collection.model;

import java.time.LocalDate;

/** Task identity for mapping orchestration failure onto legacy collection_job rows. */
public record LegacyTaskFailureContext(
    Long repositoryId, String taskType, LocalDate businessDate) {}
