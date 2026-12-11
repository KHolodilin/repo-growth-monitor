package com.kholodilin.repogrowth.identity.util;

import com.kholodilin.repogrowth.identity.config.GitHubClientConfig;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.MeResponse;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import java.util.ArrayList;
import java.util.List;

/** Pure mapper for {@link MeResponse} payloads. */
public final class MeResponseFactory {

  private MeResponseFactory() {}

  public static String loginUrl(AuthProvider provider) {
    return switch (provider) {
      case MOCK -> "/login";
      case GITHUB -> "/oauth2/authorization/" + GitHubClientConfig.REGISTRATION_ID;
      case ZITADEL, KEYCLOAK -> "/oauth2/authorization/oidc";
    };
  }

  public static MeResponse anonymous(String loginUrl) {
    return MeResponse.anonymous(loginUrl);
  }

  public static MeResponse authenticated(
      AppUser user,
      String loginUrl,
      String ownerLogin,
      boolean githubAccessConfigured,
      int trackedRepositoryCount) {
    List<String> roles = new ArrayList<>();
    for (AppRole role : user.roles()) {
      roles.add(role.name());
    }
    List<String> actions = new ArrayList<>();
    if (user.isAdmin()) {
      actions.add("MUTATE");
    }
    return new MeResponse(
        true,
        String.valueOf(user.id()),
        user.displayName(),
        roles,
        actions,
        loginUrl,
        "/logout",
        ownerLogin,
        githubAccessConfigured,
        trackedRepositoryCount);
  }
}
