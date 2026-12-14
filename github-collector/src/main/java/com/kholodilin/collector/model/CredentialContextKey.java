package com.kholodilin.collector.model;

/** Revocation key for an authorization context. */
public record CredentialContextKey(String origin, String context) {}
