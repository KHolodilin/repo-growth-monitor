package com.kholodilin.collector.model;

/** Cache key for a local per-identity GitHub pacing bucket. */
public record LocalGitHubPacerKey(String identity, String resource) {}
