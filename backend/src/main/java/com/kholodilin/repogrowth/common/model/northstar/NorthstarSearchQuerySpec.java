package com.kholodilin.repogrowth.common.model.northstar;

/** Search-query definition plus the series offset used for rank formulas. */
public record NorthstarSearchQuerySpec(String name, String query, int seriesOffset) {}
