package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Open collection task that a rebind must close before requeue. */
public record OpenCollectionTask(long id, UUID currentAttemptId) {}
