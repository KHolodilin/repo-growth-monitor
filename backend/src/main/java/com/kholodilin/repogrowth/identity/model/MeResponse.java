package com.kholodilin.repogrowth.identity.model;

import java.util.List;

/** JSON contract for {@code GET /api/v1/me}. */
public record MeResponse(
    boolean authenticated,
    String userId,
    String displayName,
    List<String> roles,
    List<String> actions,
    String loginUrl,
    String logoutUrl,
    String ownerLogin,
    boolean githubAccessConfigured,
    int trackedRepositoryCount) {

  public static MeResponse anonymous(String loginUrl) {
    return new MeResponse(
        false, null, null, List.of(), List.of(), loginUrl, "/logout", null, false, 0);
  }
}
