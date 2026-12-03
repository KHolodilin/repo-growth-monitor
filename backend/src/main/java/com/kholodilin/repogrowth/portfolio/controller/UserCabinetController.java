package com.kholodilin.repogrowth.portfolio.controller;

import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.portfolio.service.DashboardResponse;
import com.kholodilin.repogrowth.portfolio.service.UserCabinetService;
import com.kholodilin.repogrowth.portfolio.service.UserCabinetService.MembershipRepositoryResponse;
import com.kholodilin.repogrowth.portfolio.service.UserCabinetService.RefreshResponse;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public class UserCabinetController {

  public record TrackingRequest(boolean enabled) {}

  private final UserCabinetService cabinet;
  private final OwnerAccessPolicy ownerAccess;

  public UserCabinetController(UserCabinetService cabinet, OwnerAccessPolicy ownerAccess) {
    this.cabinet = cabinet;
    this.ownerAccess = ownerAccess;
  }

  @GetMapping("/repositories")
  public List<MembershipRepositoryResponse> repositories(Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return cabinet.listRepositories(user);
  }

  @PostMapping("/repositories/refresh")
  public ResponseEntity<RefreshResponse> refresh(Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return ResponseEntity.accepted().body(cabinet.refresh(user));
  }

  @PutMapping("/repositories/{id}/tracking")
  public MembershipRepositoryResponse setTracking(
      @PathVariable long id,
      @RequestBody TrackingRequest body,
      Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return cabinet.setTracking(user, id, body.enabled());
  }

  @GetMapping("/dashboard")
  public DashboardResponse dashboard(
      @RequestParam(defaultValue = "30d") String period, Authentication authentication) {
    AppUser user = ownerAccess.requireAuthenticated(authentication);
    return cabinet.dashboard(user, period);
  }
}
