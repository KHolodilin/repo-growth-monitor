package com.kholodilin.repogrowth.identity.controller;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.model.MeResponse;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.AuthProvider;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.identity.service.MeService;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.util.MeResponseFactory;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1")
public class MeController {

  private final MeService meService;
  private final AuthProvider provider;
  private final OwnerAdminService ownerAdmins;
  private final OwnerAccessPolicy ownerAccess;

  @GetMapping("/me")
  public MeResponse me(Authentication authentication) {
    String loginUrl = MeResponseFactory.loginUrl(provider);
    Long userId = authenticatedUserId(authentication);
    if (userId == null) {
      return MeResponseFactory.anonymous(loginUrl);
    }
    return meService.forUserId(userId, loginUrl);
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

  private static Long authenticatedUserId(Authentication authentication) {
    if (authentication == null
        || !authentication.isAuthenticated()
        || !(authentication.getPrincipal() instanceof AppUserPrincipal principal)) {
      return null;
    }
    return principal.userId();
  }

  public record AdminOwnerResponse(
      long id, String login, String type, boolean canManageGitHubAccess) {}
}
