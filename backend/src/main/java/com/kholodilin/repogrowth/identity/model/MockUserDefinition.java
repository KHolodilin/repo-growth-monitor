package com.kholodilin.repogrowth.identity.model;

public record MockUserDefinition(
    String username,
    String password,
    String displayName,
    boolean enabled,
    Long githubId,
    String githubLogin,
    LegacyIdentity legacyIdentity) {

  public record LegacyIdentity(String issuer, String subject) {}
}
