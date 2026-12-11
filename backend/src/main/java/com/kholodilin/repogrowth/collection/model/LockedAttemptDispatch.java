package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/**
 * Locked attempt with dispatch payload for result authorization. Payload stays opaque JSON like
 * {@link DispatchClaim#requestJson()}.
 */
public record LockedAttemptDispatch(
    UUID publicId, long nodeId, String nodeKey, UUID collectorJobId, String payloadJson) {}
