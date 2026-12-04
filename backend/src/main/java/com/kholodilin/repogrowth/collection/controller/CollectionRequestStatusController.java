package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.CollectionRequestStatusService;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Resource read for collection-request status (ТЗ {@code GET /collection-requests/{requestId}}).
 */
@RestController
@RequestMapping("/api/v1/collection-requests")
public class CollectionRequestStatusController {
  private final CollectionRequestStatusService requests;
  private final OwnerAccessPolicy ownerAccess;

  public CollectionRequestStatusController(
      CollectionRequestStatusService requests, OwnerAccessPolicy ownerAccess) {
    this.requests = requests;
    this.ownerAccess = ownerAccess;
  }

  @GetMapping("/{id}")
  public Map<String, Object> status(@PathVariable UUID id, Authentication authentication) {
    var user = ownerAccess.requireAuthenticated(authentication);
    return requests.status(id, user.id(), ownerAccess.administeredOwnerIdsFor(user));
  }
}
