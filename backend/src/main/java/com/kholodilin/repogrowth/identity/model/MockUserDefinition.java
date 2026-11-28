package com.kholodilin.repogrowth.identity.model;

public record MockUserDefinition(
    String username, String password, String displayName, boolean enabled) {}
