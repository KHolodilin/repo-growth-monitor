package com.kholodilin.repogrowth.collection.model;

import java.time.Instant;
import java.util.UUID;

/** Typed GitHub request-permit row (no JDBC types). */
public record PermitRow(
    UUID permitId,
    String identityKey,
    String nodeKey,
    UUID attemptId,
    String resource,
    Instant leasedUntil,
    long banGeneration,
    Instant sendStartedAt) {
  /** Legacy constructor without beginSend columns. */
  public PermitRow(
      UUID permitId,
      String identityKey,
      String nodeKey,
      UUID attemptId,
      String resource,
      Instant leasedUntil) {
    this(permitId, identityKey, nodeKey, attemptId, resource, leasedUntil, 0L, null);
  }
}
