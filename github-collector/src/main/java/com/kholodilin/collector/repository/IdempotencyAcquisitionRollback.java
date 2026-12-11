package com.kholodilin.collector.repository;

import com.kholodilin.idempotency.model.IdempotencyKey;

/**
 * Explicit rollback for an in-flight idempotency acquisition. Required by acceptance so a store
 * swap cannot silently drop rollback capability.
 */
public interface IdempotencyAcquisitionRollback {
  void rollback(IdempotencyKey key);
}
