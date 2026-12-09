package com.kholodilin.repogrowth.traffic.util;

import com.kholodilin.repogrowth.traffic.service.TrafficCompleteness.Notice;
import com.kholodilin.repogrowth.traffic.service.TrafficCompleteness.Reason;
import com.kholodilin.repogrowth.traffic.service.TrafficCompleteness.TrafficJobState;
import java.time.LocalDate;
import java.util.Set;
import com.kholodilin.repogrowth.traffic.service.TrafficCompleteness;

/** Portfolio-period traffic completeness notices. */
public final class PortfolioTrafficCompleteness {

  private PortfolioTrafficCompleteness() {}

  public static Notice portfolio(
      LocalDate today,
      boolean windowOpen,
      LocalDate periodFrom,
      LocalDate periodTo,
      Set<LocalDate> storedInPeriod,
      LocalDate lastStored,
      TrafficJobState job) {
    boolean todayInPeriod = !today.isBefore(periodFrom) && !today.isAfter(periodTo);
    boolean yesterdayStored = lastStored != null && !lastStored.isBefore(today.minusDays(1));
    Notice runNotice =
        todayInPeriod ? TrafficCompleteness.status(today, windowOpen, yesterdayStored, job) : null;
    if (runNotice != null && runNotice.reason() != Reason.GITHUB_DATA_MISSING) {
      return new Notice(runNotice.reason(), runNotice.date(), lastStored);
    }
    LocalDate latestMissing = latestMissingDay(periodFrom, periodTo, today, storedInPeriod);
    if (latestMissing == null || runNotice == null) {
      return null;
    }
    return new Notice(Reason.GITHUB_DATA_MISSING, latestMissing, lastStored);
  }

  private static LocalDate latestMissingDay(
      LocalDate periodFrom, LocalDate periodTo, LocalDate today, Set<LocalDate> storedInPeriod) {
    LocalDate expectedEnd = periodTo.isBefore(today.minusDays(1)) ? periodTo : today.minusDays(1);
    if (periodFrom.isAfter(expectedEnd)) {
      return null;
    }
    LocalDate latestMissing = null;
    boolean storedAfter = false;
    for (LocalDate day = periodFrom; !day.isAfter(expectedEnd); day = day.plusDays(1)) {
      if (storedInPeriod.contains(day)) {
        if (latestMissing != null) {
          storedAfter = true;
        }
        continue;
      }
      latestMissing = day;
      storedAfter = false;
    }
    return storedAfter ? null : latestMissing;
  }
}
