package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Latest collection_task row for one request key, used when coalescing or rebinding. */
public record LatestCollectionTask(
    long id, String state, UUID currentAttemptId, UUID authorizationContext) {}
