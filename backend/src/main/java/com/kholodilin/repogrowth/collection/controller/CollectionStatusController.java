package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.CollectionStatusService;
import com.kholodilin.repogrowth.collection.service.CollectionStatusService.CollectionStatusResponse;
import com.kholodilin.repogrowth.common.api.ApiSurface;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Compact collection status for header UI ({@link ApiSurface#RESOURCE}). Layout must not poll the
 * full admin dashboard for progress. Callers only see repositories under their {@code owner_admin}
 * assignments.
 */
@RestController
@RequestMapping("/api/v1")
public class CollectionStatusController {

  private final CollectionStatusService status;
  private final OwnerAccessPolicy ownerAccess;

  public CollectionStatusController(CollectionStatusService status, OwnerAccessPolicy ownerAccess) {
    this.status = status;
    this.ownerAccess = ownerAccess;
  }

  @GetMapping("/collection-status")
  public CollectionStatusResponse collectionStatus(
      @RequestParam(required = false) String owner, Authentication authentication) {
    return status.status(owner, ownerAccess.administeredOwnerIds(authentication));
  }
}
