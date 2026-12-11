package com.kholodilin.repogrowth.collection.model;

import java.util.UUID;

/** Active credential-scoped discovery request header. */
public record ActiveCollectionRequestRef(long id, UUID publicId) {}
