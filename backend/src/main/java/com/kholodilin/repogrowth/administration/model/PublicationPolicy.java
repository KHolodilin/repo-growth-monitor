package com.kholodilin.repogrowth.administration.model;

/** Desired publication flags for a repository. */
public record PublicationPolicy(
    boolean dashboard,
    boolean traffic,
    boolean stats,
    boolean search,
    boolean topics,
    boolean growthEvents) {}
