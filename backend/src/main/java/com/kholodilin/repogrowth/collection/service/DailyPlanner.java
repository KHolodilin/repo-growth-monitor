package com.kholodilin.repogrowth.collection.service;

import com.kholodilin.repogrowth.collection.service.PlanningWindow;
import com.kholodilin.repogrowth.collection.service.SnapshotSchedule;
import com.kholodilin.repogrowth.collection.repository.PlannerSlotJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.CollectionSettings;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class DailyPlanner {

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.kholodilin.repogrowth.collection.service.CollectionRequestService requestService;

  private final PlanningWindow planningWindow;
  private final CollectionSettings collectionSettings;
  private final SnapshotSchedule snapshotSchedule;
  private final PlannerSlotJdbcRepository slotRepository;

  public DailyPlanner(
      PlanningWindow planningWindow,
      CollectionSettings collectionSettings,
      SnapshotSchedule snapshotSchedule,
      PlannerSlotJdbcRepository slotRepository) {
    this.planningWindow = planningWindow;
    this.collectionSettings = collectionSettings;
    this.snapshotSchedule = snapshotSchedule;
    this.slotRepository = slotRepository;
  }

  @Scheduled(fixedDelayString = "${collection.planner.interval}")
  public void tick() {
    if (!collectionSettings.roleEnabled() || !collectionSettings.planner().enabled()) {
      log.debug("Planner skipped, scheduling disabled");
      return;
    }
    if (requestService == null) {
      log.debug("Planner skipped, collector orchestration is disabled");
      return;
    }
    if (!planningWindow.isOpen()) {
      log.debug("Planner skipped, outside strict window");
      return;
    }
    planDue();
  }

  public PlannerResult planNow(boolean requireWindow) {
    if (!collectionSettings.roleEnabled())
      throw ApiException.validation("Collection planning is disabled in this role");
    if (requestService == null) {
      throw ApiException.serviceUnavailable("Collector orchestration is required");
    }
    if (requireWindow && !planningWindow.isOpen()) {
      throw ApiException.validation("Collection planner is outside the configured strict window");
    }
    return planDue();
  }

  private PlannerResult planDue() {
    LocalDate date = planningWindow.businessDate();
    Optional<LocalTime> slot = pendingSnapshot(date);
    var counts = requestService.scheduled(date, slot.map(LocalTime::toString).orElse(null));
    if (slot.isPresent()) {
      slotRepository.save(date, slot.get());
      log.info("Planner snapshot slot={} businessDate={}", slot.get(), date);
    }
    return new PlannerResult(
        true, counts.repositories(), counts.queries(), counts.watches(), date.toString());
  }

  private Optional<LocalTime> pendingSnapshot(LocalDate date) {
    CollectionSettings.Planner planner = collectionSettings.planner();
    Optional<LocalTime> due =
        snapshotSchedule.due(
            planningWindow.localTime(),
            planningWindow.from(),
            planningWindow.to(),
            planner.snapshotInterval());
    if (due.isEmpty()) {
      return Optional.empty();
    }
    Optional<LocalTime> applied = slotRepository.find(date);
    if (applied.isPresent() && !due.get().isAfter(applied.get())) {
      return Optional.empty();
    }
    return due;
  }

  public record PlannerResult(
      boolean planned,
      int collectionRepositories,
      int searchQueries,
      int topicWatches,
      String businessDate) {}
}
