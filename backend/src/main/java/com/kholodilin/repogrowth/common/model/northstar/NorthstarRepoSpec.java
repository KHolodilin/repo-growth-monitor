package com.kholodilin.repogrowth.common.model.northstar;

import java.util.List;

/** Deterministic repository fixture for the northstar mock seed catalog. */
public record NorthstarRepoSpec(
    long githubId,
    String ownerLogin,
    String name,
    boolean privateRepo,
    String language,
    int stars,
    int watchers,
    int forks,
    int openIssues,
    List<String> topics) {}
