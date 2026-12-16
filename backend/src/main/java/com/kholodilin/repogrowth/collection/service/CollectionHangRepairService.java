package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.repository.CollectionHangRepairJdbcRepository;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dry-run / apply repair for expired ACTIVE collection requests that no longer have live in-flight
 * work. Fixture-oriented: callers pass repository public ids or omit for a bounded scan.
 */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(
    name = {"rgm.orchestration.enabled", "rgm.credentials.enabled"},
    havingValue = "true")
public class CollectionHangRepairService {
  private final CollectionHangRepairJdbcRepository repair;

  @Transactional(readOnly = true)
  public Map<String, Object> dryRun(List<UUID> requestPublicIds, Duration stalledAfter, int limit) {
    List<Map<String, Object>> candidates =
        repair.findExpiredActive(requestPublicIds, stalledAfter, limit);
    Map<String, Object> report = new LinkedHashMap<>();
    report.put("dryRun", true);
    report.put("count", candidates.size());
    report.put("candidates", candidates);
    return report;
  }

  @Transactional
  public Map<String, Object> apply(List<UUID> requestPublicIds, Duration stalledAfter, int limit) {
    List<Map<String, Object>> candidates =
        repair.findExpiredActive(requestPublicIds, stalledAfter, limit);
    int repaired = 0;
    for (Map<String, Object> row : candidates) {
      Object id = row.get("requestId");
      if (id instanceof Number number) {
        repaired += repair.cancelExpiredActive(number.longValue(), stalledAfter);
      }
    }
    Map<String, Object> report = new LinkedHashMap<>();
    report.put("dryRun", false);
    report.put("count", candidates.size());
    report.put("repaired", repaired);
    report.put("candidates", candidates);
    return report;
  }
}
