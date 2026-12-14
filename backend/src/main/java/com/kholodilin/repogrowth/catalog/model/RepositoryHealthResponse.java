package com.kholodilin.repogrowth.catalog.model;

import java.util.List;

public record RepositoryHealthResponse(
    List<HealthCheckItem> discoverability, List<HealthCheckItem> communityStandards) {}
