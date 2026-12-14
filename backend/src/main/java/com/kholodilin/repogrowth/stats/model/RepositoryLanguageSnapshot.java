package com.kholodilin.repogrowth.stats.model;

import java.time.Instant;
import java.util.List;

/** Stored language breakdown for one successful collection observation. */
public record RepositoryLanguageSnapshot(
    long id,
    long repositoryId,
    String observationId,
    Instant observedAt,
    boolean empty,
    Instant createdAt,
    List<RepositoryLanguageBytes> bytesByLanguage) {}
