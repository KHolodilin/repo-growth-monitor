package com.kholodilin.collector.repository;

import com.kholodilin.collector.model.InMemoryPersistenceSlot;
import com.kholodilin.idempotency.model.*;
import com.kholodilin.idempotency.spi.PersistenceStore;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

/**
 * Process-local PersistenceStore for the idempotency starter.
 *
 * <p>Mirrors JDBC unique-index semantics: concurrent {@link #acquire} calls for the same key block
 * while a {@code PROCESSING} row is held, then either insert or return {@code false} so the caller
 * can replay the committed terminal record. Same-thread re-acquire while still {@code PROCESSING}
 * returns {@code false} without waiting (matches single-executor unit tests).
 */
@Repository
@ConditionalOnProperty(name = "collector.runtime.enabled", havingValue = "true")
public final class InMemoryPersistenceStore
    implements PersistenceStore, IdempotencyAcquisitionRollback {
  private final ConcurrentHashMap<IdempotencyKey, InMemoryPersistenceSlot> slots =
      new ConcurrentHashMap<>();
  private final ConcurrentHashMap<IdempotencyKey, Object> monitors = new ConcurrentHashMap<>();

  @Override
  public Optional<IdempotencyRecord> find(IdempotencyKey key) {
    Objects.requireNonNull(key);
    InMemoryPersistenceSlot slot = slots.get(key);
    return slot == null ? Optional.empty() : Optional.of(slot.record());
  }

  @Override
  public boolean acquire(
      IdempotencyKey key, String requestHash, Instant createdAt, Instant expiresAt) {
    Objects.requireNonNull(key);
    Objects.requireNonNull(requestHash);
    Objects.requireNonNull(createdAt);
    // expiresAt is @Nullable on PersistenceStore (idempotency-core 1.2.0); record keeps null.
    Object monitor = monitors.computeIfAbsent(key, ignored -> new Object());
    synchronized (monitor) {
      while (true) {
        AtomicReference<Boolean> outcome = new AtomicReference<>();
        slots.compute(
            key,
            (ignored, existing) -> {
              if (existing == null) {
                outcome.set(Boolean.TRUE);
                return new InMemoryPersistenceSlot(
                    IdempotencyRecord.processing(key, requestHash, createdAt, expiresAt),
                    Thread.currentThread());
              }
              if (existing.record().status().isTerminal()
                  || Thread.currentThread().equals(existing.owner())) {
                outcome.set(Boolean.FALSE);
                return existing;
              }
              return existing;
            });
        Boolean decided = outcome.get();
        if (decided != null) {
          return decided;
        }
        try {
          monitor.wait();
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException(
              "Interrupted while waiting for idempotency acquire " + key, interrupted);
        }
      }
    }
  }

  @Override
  public void complete(
      IdempotencyKey key, String resultType, String resultPayload, Instant completedAt) {
    Objects.requireNonNull(key);
    Objects.requireNonNull(completedAt);
    // resultType and resultPayload are @Nullable on PersistenceStore; record keeps nulls.
    finish(
        key,
        existing -> {
          if (existing == null || existing.status() != IdempotencyStatus.PROCESSING) {
            throw new IllegalStateException(
                "Idempotency complete for " + key + " affected 0 rows, expected exactly 1");
          }
          return existing.completed(resultType, resultPayload, completedAt);
        });
  }

  @Override
  public void reject(
      IdempotencyKey key, String errorCode, String resultPayload, Instant completedAt) {
    Objects.requireNonNull(key);
    Objects.requireNonNull(errorCode);
    Objects.requireNonNull(completedAt);
    // resultPayload maps to SPI detailsPayload (@Nullable); record keeps null.
    finish(
        key,
        existing -> {
          if (existing == null || existing.status() != IdempotencyStatus.PROCESSING) {
            throw new IllegalStateException(
                "Idempotency reject for " + key + " affected 0 rows, expected exactly 1");
          }
          return existing.rejected(errorCode, resultPayload, completedAt);
        });
  }

  /**
   * Rolls back an unfinished acquisition after the owning call fails. Unlike JDBC, this store has
   * no transaction manager to remove a PROCESSING row when an action or serialization throws.
   * Completed records and another thread's in-flight operation must remain intact.
   */
  public void rollback(IdempotencyKey key) {
    Objects.requireNonNull(key);
    Object monitor = monitors.computeIfAbsent(key, ignored -> new Object());
    synchronized (monitor) {
      slots.computeIfPresent(
          key,
          (ignored, existing) ->
              existing.record().status() == IdempotencyStatus.PROCESSING
                      && Thread.currentThread().equals(existing.owner())
                  ? null
                  : existing);
      monitor.notifyAll();
    }
  }

  /**
   * Drops expired terminal idempotency rows. Never evicts live {@code PROCESSING} acquisitions —
   * those must finish via {@link #complete}, {@link #reject}, or {@link #rollback}.
   *
   * @return number of removed keys
   */
  public int purgeExpired(Instant now) {
    Objects.requireNonNull(now);
    int removed = 0;
    for (IdempotencyKey key : List.copyOf(slots.keySet())) {
      Object monitor = monitors.computeIfAbsent(key, ignored -> new Object());
      synchronized (monitor) {
        InMemoryPersistenceSlot slot = slots.get(key);
        if (slot == null) {
          continue;
        }
        IdempotencyRecord record = slot.record();
        if (record.status() == IdempotencyStatus.PROCESSING) {
          continue;
        }
        Instant expiresAt = record.expiresAt();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
          slots.remove(key);
          removed++;
          monitor.notifyAll();
        }
      }
    }
    return removed;
  }

  /** Test/helper hook to drop all process-local records. */
  public void clear() {
    slots.clear();
    for (Object monitor : monitors.values()) {
      synchronized (monitor) {
        monitor.notifyAll();
      }
    }
    monitors.clear();
  }

  private void finish(IdempotencyKey key, UnaryOperator<IdempotencyRecord> update) {
    Object monitor = monitors.computeIfAbsent(key, ignored -> new Object());
    synchronized (monitor) {
      slots.compute(
          key,
          (ignored, current) -> {
            IdempotencyRecord updated = update.apply(current == null ? null : current.record());
            return new InMemoryPersistenceSlot(updated, null);
          });
      monitor.notifyAll();
    }
  }
}
