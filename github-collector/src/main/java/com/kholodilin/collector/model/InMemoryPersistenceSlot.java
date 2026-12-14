package com.kholodilin.collector.model;

import com.kholodilin.idempotency.model.IdempotencyRecord;
import lombok.Value;
import lombok.experimental.Accessors;

/** Process-local idempotency row plus the thread that owns an in-flight acquire. */
@Value
@Accessors(fluent = true)
public class InMemoryPersistenceSlot {
  IdempotencyRecord record;
  Thread owner;
}
