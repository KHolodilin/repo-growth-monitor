package com.kholodilin.repogrowth.collection.controller;

import com.kholodilin.repogrowth.collection.service.CollectorRecoveryDiagnosticsService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only diagnostics. Never returns tokens, source payloads or configured secret endpoints. */
@RequiredArgsConstructor
@RestController
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectorRecoveryDiagnosticsController {
  private final CollectorRecoveryDiagnosticsService diagnostics;

  @GetMapping("/api/v1/admin/collectors")
  public Map<String, Object> status() {
    return diagnostics.status();
  }
}
