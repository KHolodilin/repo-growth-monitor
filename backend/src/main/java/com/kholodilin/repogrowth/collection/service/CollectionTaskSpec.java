package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import java.time.LocalDate;

/** One collection task to enqueue onto a repository request. */
record CollectionTaskSpec(TaskType type, String key, Parameters parameters, LocalDate date) {
  CollectionTaskSpec(TaskType type, String key, Parameters parameters) {
    this(type, key, parameters, null);
  }

  LocalDate dateOr(LocalDate fallback) {
    return date != null ? date : fallback;
  }
}
