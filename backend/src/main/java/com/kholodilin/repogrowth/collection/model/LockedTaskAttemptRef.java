package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Locked task reference for monitor progress updates. */
public record LockedTaskAttemptRef(long id, UUID currentAttemptId, String state) {}
