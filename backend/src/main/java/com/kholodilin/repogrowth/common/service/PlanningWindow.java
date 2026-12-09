package com.kholodilin.repogrowth.common.service;

import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.CollectionSettings;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
public class PlanningWindow {

  private final CollectionSettings collectionSettings;
  private final Clock clock;
  private final AppSettings appSettings;

  public boolean isOpen() {
    LocalTime now = localTime();
    LocalTime from = collectionSettings.planner().from();
    LocalTime to = collectionSettings.planner().to();
    return !now.isBefore(from) && now.isBefore(to);
  }

  public LocalTime localTime() {
    return LocalTime.now(clock);
  }

  public LocalDate businessDate() {
    return LocalDate.now(clock);
  }

  public ZoneId zoneId() {
    return ZoneId.of(appSettings.timezone());
  }

  public LocalTime from() {
    return collectionSettings.planner().from();
  }

  public LocalTime to() {
    return collectionSettings.planner().to();
  }
}
