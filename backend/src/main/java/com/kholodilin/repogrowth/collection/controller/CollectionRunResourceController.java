package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.CollectionRunQueryService;
import com.kholodilin.repogrowth.common.api.CollectionRunResponses.CollectionRunResponse;
import com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Resource read for collection runs (ТЗ {@code GET /collection-runs/{id}}). */
@RestController
@RequestMapping("/api/v1/collection-runs")
public class CollectionRunResourceController {

  private final CollectionRunQueryService runs;
  private final OwnerAccessPolicy ownerAccess;

  public CollectionRunResourceController(
      CollectionRunQueryService runs, OwnerAccessPolicy ownerAccess) {
    this.runs = runs;
    this.ownerAccess = ownerAccess;
  }

  @GetMapping("/{id}")
  public CollectionRunResponse getRun(@PathVariable long id, Authentication authentication) {
    return runs.get(id, ownerAccess.administeredOwnerIds(authentication));
  }
}
