package com.kholodilin.repogrowth.identity.controller;

import com.kholodilin.repogrowth.identity.config.GitHubClientConfig;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.identity.service.AdminOwnerService;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.PersonalCabinetSignals;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class MeController {

  private final UserAccountService users;
  private final AuthProvider provider;
  private final AdminOwnerService adminOwners;
  private final OwnerAdminService ownerAdmins;
  private final OwnerAccessPolicy ownerAccess;
  private final ObjectProvider<PersonalCabinetSignals> cabinetSignals;

  public MeController(
      UserAccountService users,
      AuthProvider provider,
      AdminOwnerService adminOwners,
      OwnerAdminService ownerAdmins,
      OwnerAccessPolicy ownerAccess,
      ObjectProvider<PersonalCabinetSignals> cabinetSignals) {
    this.users = users;
    this.provider = provider;
    this.adminOwners = adminOwners;
    this.ownerAdmins = ownerAdmins;
    this.ownerAccess = ownerAccess;
    this.cabinetSignals = cabinetSignals;
  }

  @GetMapping("/me")
  public MeResponse me(Authentication authentication) {
    String loginUrl =
        switch (provider) {
          case MOCK -> "/login";
          case GITHUB -> "/oauth2/authorization/" + GitHubClientConfig.REGISTRATION_ID;
          case ZITADEL, KEYCLOAK -> "/oauth2/authorization/oidc";
        };
    if (authentication == null
        || !authentication.isAuthenticated()
        || !(authentication.getPrincipal() instanceof AppUserPrincipal principal)) {
      return MeResponse.anonymous(loginUrl);
    }
    AppUser user = users.findById(principal.userId()).orElse(null);
    if (user == null || !user.enabled()) {
      return MeResponse.anonymous(loginUrl);
    }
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

  @GetMapping("/me/admin-owners")
  public List<AdminOwnerResponse> adminOwners(Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return ownerAdmins.listForUser(user.id()).stream()
        .map(row ->
            new AdminOwnerResponse(
                row.ownerId(), row.login(), row.ownerType(), row.canManageGitHubAccess()))
        .toList();
  }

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
    static MeResponse anonymous(String loginUrl) {
      return new MeResponse(
          false, null, null, List.of(), List.of(), loginUrl, "/logout", null, false, 0);
    }
  }

  public record AdminOwnerResponse(
      long id, String login, String type, boolean canManageGitHubAccess) {}
}
