package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Locked collection_task row for result ingestion and history application. */
public record IngestionCollectionTaskRow(
    long id,
    long requestId,
    UUID publicId,
    Long repositoryId,
    UUID currentAttemptId,
    String state,
    String targetKey,
    String configurationSnapshotJson) {}
