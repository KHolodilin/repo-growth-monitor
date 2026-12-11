package com.kholodilin.repogrowth.catalog.model;

/**
 * One owner on the published landing directory. Totals are {@code null} when the owner has no
 * complete published stats; {@code complete}/{@code contributorsComplete} are {@code null} when no
 * stats-published repository exists.
 */
public record PublishedOwnerDirectoryRow(
    long ownerId,
    String login,
    String type,
    String canonicalPath,
    long repositories,
    Long stars,
    Long forks,
    Long watchers,
    Boolean complete,
    Long contributors,
    Boolean contributorsComplete) {}
