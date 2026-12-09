package com.kholodilin.collector.repository;

import com.kholodilin.idempotency.model.IdempotencyRecord;

/** Process-local idempotency row plus the thread that owns an in-flight acquire. */
public final class InMemoryPersistenceSlot {
  private final IdempotencyRecord record;
  private final Thread owner;

  public InMemoryPersistenceSlot(IdempotencyRecord record, Thread owner) {
    this.record = record;
    this.owner = owner;
  }

  public IdempotencyRecord record() {
    return record;
  }

  public Thread owner() {
    return owner;
  }
}
