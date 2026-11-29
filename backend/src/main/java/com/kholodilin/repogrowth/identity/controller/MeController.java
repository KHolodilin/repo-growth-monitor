package com.kholodilin.repogrowth.identity.controller;

import com.kholodilin.repogrowth.administration.service.AdminOwnerService;
import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.util.ArrayList;
import java.util.List;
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

  public MeController(
      UserAccountService users, AuthProvider provider, AdminOwnerService adminOwners) {
    this.users = users;
    this.provider = provider;
    this.adminOwners = adminOwners;
  }

  @GetMapping("/me")
  public MeResponse me(Authentication authentication) {
    String loginUrl = provider == AuthProvider.MOCK ? "/login" : "/oauth2/authorization/oidc";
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
    return new MeResponse(
        true,
        String.valueOf(user.id()),
        user.displayName(),
        roles,
        actions,
        loginUrl,
        "/logout",
        ownerLogin);
  }

  public record MeResponse(
      boolean authenticated,
      String userId,
      String displayName,
      List<String> roles,
      List<String> actions,
      String loginUrl,
      String logoutUrl,
      String ownerLogin) {
    static MeResponse anonymous(String loginUrl) {
      return new MeResponse(false, null, null, List.of(), List.of(), loginUrl, "/logout", null);
    }
  }
}
