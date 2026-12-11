package com.kholodilin.collector.model;

import java.time.Instant;

/** Project mapping onto a secret key (null secret means failure backoff). */
public record CredentialMapping(CredentialSecretKey secret, Instant until) {}
