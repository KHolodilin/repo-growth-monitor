package com.kholodilin.repogrowth.common.model;

import java.time.Duration;

/** Plain publication / public-dashboard freshness settings. */
public record PublicationSettings(Duration verificationMaxAge) {}
