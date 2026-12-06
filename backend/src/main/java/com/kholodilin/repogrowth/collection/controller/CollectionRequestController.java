package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.CollectionRequestService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.identity.model.OwnerAdminAssignment;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only repository discovery refresh. Per-repository collect aliases removed; use {@link
 * CollectionResourceController} {@code POST /api/v1/repositories/{id}/collections}.
 */
@RestController
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
@RequestMapping("/api/v1/admin/repositories")
public class CollectionRequestController {
  private final PlanningWindow window;
  private final OwnerAccessPolicy ownerAccess;
  private final OwnerAdminService ownerAdmins;

  @org.springframework.beans.factory.annotation.Autowired private CollectionRequestService requests;

  public CollectionRequestController(
      PlanningWindow window, OwnerAccessPolicy ownerAccess, OwnerAdminService ownerAdmins) {
    this.window = window;
    this.ownerAccess = ownerAccess;
    this.ownerAdmins = ownerAdmins;
  }

  @PostMapping("/refresh")
  public ResponseEntity<java.util.List<CollectionRequestService.Created>> refresh(
      Authentication authentication) {
    var user = ownerAccess.requireAuthenticated(authentication);
    Set<Long> allowed =
        ownerAdmins.listForUser(user.id()).stream()
            .map(OwnerAdminAssignment::ownerId)
            .collect(Collectors.toUnmodifiableSet());
    if (allowed.isEmpty()) {
      throw ApiException.forbidden("Owner admin assignment required to refresh repositories");
    }
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(requests.refresh(window.businessDate(), allowed));
  }
}
