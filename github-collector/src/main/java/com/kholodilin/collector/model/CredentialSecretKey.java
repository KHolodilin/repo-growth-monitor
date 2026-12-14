package com.kholodilin.collector.model;

/** Identity of one cached credential secret version. */
public record CredentialSecretKey(String origin, String context, String ref, String version) {}
