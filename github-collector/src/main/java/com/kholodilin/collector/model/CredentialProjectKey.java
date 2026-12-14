package com.kholodilin.collector.model;

/** Cache key for a job's project→secret mapping. */
public record CredentialProjectKey(String origin, String githubId, String context, String ref) {}
