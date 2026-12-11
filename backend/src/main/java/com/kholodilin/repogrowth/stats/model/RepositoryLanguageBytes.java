package com.kholodilin.repogrowth.stats.model;

/** One language row stored on a {@link RepositoryLanguageSnapshot}. */
public record RepositoryLanguageBytes(String language, long bytes) {}
