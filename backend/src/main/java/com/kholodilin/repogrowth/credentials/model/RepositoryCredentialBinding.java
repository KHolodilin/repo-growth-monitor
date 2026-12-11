package com.kholodilin.repogrowth.credentials.model;

import java.util.UUID;

/** Active repository-to-credential binding exposed for task authorization scope. */
public record RepositoryCredentialBinding(UUID authorizationContext, String ref) {}
