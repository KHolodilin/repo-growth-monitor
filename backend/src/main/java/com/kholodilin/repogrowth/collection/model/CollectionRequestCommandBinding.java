package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Stored idempotency binding for CREATE_COLLECTION_REQUEST. */
public record CollectionRequestCommandBinding(
    long repositoryId, long requestId, UUID publicId, boolean coalesced) {}
