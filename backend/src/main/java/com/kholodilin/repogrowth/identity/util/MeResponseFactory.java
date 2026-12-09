package com.kholodilin.repogrowth.identity.util;

import com.kholodilin.repogrowth.identity.config.GitHubClientConfig;
import com.kholodilin.repogrowth.identity.controller.MeController.MeResponse;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.service.AdminOwnerService;
import com.kholodilin.repogrowth.identity.service.PersonalCabinetSignals;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;

/** Builds {@link MeResponse} payloads for {@code /api/v1/me}. */
public final class MeResponseFactory {

  private MeResponseFactory() {}

  public static String loginUrl(AuthProvider provider) {
    return switch (provider) {
      case MOCK -> "/login";
      case GITHUB -> "/oauth2/authorization/" + GitHubClientConfig.REGISTRATION_ID;
      case ZITADEL, KEYCLOAK -> "/oauth2/authorization/oidc";
    };
  }

  public static MeResponse from(
      Authentication authentication,
      String loginUrl,
      UserAccountService users,
      AdminOwnerService adminOwners,
      ObjectProvider<PersonalCabinetSignals> cabinetSignals) {
    if (authentication == null
        || !authentication.isAuthenticated()
        || !(authentication.getPrincipal() instanceof AppUserPrincipal principal)) {
      return MeResponse.anonymous(loginUrl);
    }
    AppUser user = users.findById(principal.userId()).orElse(null);
    if (user == null || !user.enabled()) {
      return MeResponse.anonymous(loginUrl);
    }
    return authenticated(user, loginUrl, adminOwners, cabinetSignals);
  }

  private static MeResponse authenticated(
      AppUser user,
      String loginUrl,
      AdminOwnerService adminOwners,
      ObjectProvider<PersonalCabinetSignals> cabinetSignals) {
    List<String> roles = new ArrayList<>();
    for (AppRole role : user.roles()) {
      roles.add(role.name());
    }
    List<String> actions = new ArrayList<>();
    String ownerLogin = null;
    if (user.isAdmin()) {
      actions.add("MUTATE");
      ownerLogin = adminOwners.ownerLogin().orElse(null);
    }
    PersonalCabinetSignals cabinet = cabinetSignals.getIfAvailable();
    boolean githubAccessConfigured = cabinet != null && cabinet.githubAccessConfigured(user.id());
    int trackedRepositoryCount = cabinet == null ? 0 : cabinet.trackedRepositoryCount(user.id());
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
