package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.CollectionHangRepairService;
import com.kholodilin.repogrowth.collection.service.CollectorRecoveryDiagnosticsService;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Admin-only diagnostics. Never returns tokens, source payloads or configured secret endpoints. */
@RestController
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectorRecoveryDiagnosticsController {
  private final CollectorRecoveryDiagnosticsService diagnostics;
  private final ObjectProvider<CollectionHangRepairService> hangRepair;

  public CollectorRecoveryDiagnosticsController(
      CollectorRecoveryDiagnosticsService diagnostics,
      ObjectProvider<CollectionHangRepairService> hangRepair) {
    this.diagnostics = diagnostics;
    this.hangRepair = hangRepair;
  }

  @GetMapping("/api/v1/admin/collectors")
  public Map<String, Object> status() {
    return diagnostics.status();
  }

  /**
   * Dry-run (default) or apply hang repair for expired ACTIVE requests. Pass request public ids for
   * fixtures; omit for a bounded scan. No hard-coded production ids.
   */
  @PostMapping("/api/v1/admin/collectors/hang-repair")
  public Map<String, Object> hangRepair(
      @RequestParam(defaultValue = "true") boolean dryRun,
      @RequestParam(required = false) List<UUID> requestIds,
      @RequestParam(defaultValue = "25m") Duration stalledAfter,
      @RequestParam(defaultValue = "100") int limit) {
    CollectionHangRepairService repair = hangRepair.getIfAvailable();
    if (repair == null) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Hang repair requires credentials orchestration");
    }
    if (dryRun) {
      return repair.dryRun(requestIds, stalledAfter, limit);
    }
    return repair.apply(requestIds, stalledAfter, limit);
  }
}
