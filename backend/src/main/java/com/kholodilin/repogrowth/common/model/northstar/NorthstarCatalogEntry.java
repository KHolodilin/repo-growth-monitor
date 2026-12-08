package com.kholodilin.repogrowth.common.model.northstar;

/**
 * One published owner+repository assignment in the northstar catalog, with a global ordinal used by
 * metric formulas.
 */
public record NorthstarCatalogEntry(
    long ownerGithubId, String ownerLogin, NorthstarRepoSpec spec, int ordinal) {}
