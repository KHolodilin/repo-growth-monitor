package com.kholodilin.repogrowth.collection.model;

import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.time.LocalDate;

/** One collection task to enqueue onto a repository request. */
public record CollectionTaskSpec(TaskType type, String key, Parameters parameters, LocalDate date) {
  public CollectionTaskSpec(TaskType type, String key, Parameters parameters) {
    this(type, key, parameters, null);
  }

  public LocalDate dateOr(LocalDate fallback) {
    return date != null ? date : fallback;
  }
}
