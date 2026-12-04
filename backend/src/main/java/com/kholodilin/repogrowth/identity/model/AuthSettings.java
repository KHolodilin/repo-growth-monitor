package com.kholodilin.repogrowth.identity.model;

import java.time.Duration;

/** Plain auth session / OIDC / mock-catalog settings used outside configuration. */
public record AuthSettings(
    Duration sessionIdle,
    Duration sessionAbsolute,
    String oidcIssuerUri,
    String mockUsersLocation,
    boolean mock) {}
