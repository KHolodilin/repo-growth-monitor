package com.kholodilin.repogrowth.common.model.northstar;

/** Topic-watch definition plus the series offset used for rank formulas. */
public record NorthstarTopicWatchSpec(String topic, String language, int seriesOffset) {}
