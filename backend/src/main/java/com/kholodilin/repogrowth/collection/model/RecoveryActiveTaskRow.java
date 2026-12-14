package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Active collection_task row locked during assignment recovery. */
public record RecoveryActiveTaskRow(
    long id,
    long requestId,
    UUID currentAttemptId,
    String state,
    Long repositoryId,
    UUID authorizationContext) {}
