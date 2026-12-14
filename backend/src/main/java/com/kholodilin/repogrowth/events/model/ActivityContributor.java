package com.kholodilin.repogrowth.events.model;

/** Contributor observation used for growth-event detection. */
public record ActivityContributor(String login, String type) {}
