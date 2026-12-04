package com.kholodilin.repogrowth.traffic.service;

import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.SourceObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.contracts.CollectorProtocol.TrafficDay;
import com.kholodilin.repogrowth.traffic.repository.TrafficJdbcRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Traffic-owned persistence for TRAFFIC / REFERRERS / POPULAR_PATHS snapshots. */
@Service
public class TrafficSnapshotApply {
  private final TrafficJdbcRepository traffic;
  private final ServicePathClassifier paths;

  public TrafficSnapshotApply(TrafficJdbcRepository traffic, ServicePathClassifier paths) {
    this.traffic = traffic;
    this.paths = paths;
  }

  @Transactional
  public void applyTraffic(long repository, Snapshot snapshot) {
    for (TrafficDay day : snapshot.traffic()) {
      if (day.views() != null
          && day.visitors() != null
          && day.clones() != null
          && day.uniqueCloners() != null)
        traffic.upsertDaily(
            repository,
            day.date(),
            Math.toIntExact(day.views()),
            Math.toIntExact(day.visitors()),
            Math.toIntExact(day.clones()),
            Math.toIntExact(day.uniqueCloners()));
      else
        traffic.upsertDailyPartial(
            repository, day.date(), day.views(), day.visitors(), day.clones(), day.uniqueCloners());
    }
  }

  @Transactional
  public LocalDate applySources(long repository, TaskType type, Snapshot snapshot) {
    LocalDate date = snapshot.observedAt().atZone(ZoneOffset.UTC).toLocalDate();
    if (type == TaskType.REFERRERS) traffic.deleteReferrerSnapshot(repository, date);
    else traffic.deletePathSnapshot(repository, date);
    for (SourceObservation row : snapshot.sources()) {
      if (type == TaskType.REFERRERS)
        traffic.insertReferrers(
            repository,
            date,
            snapshot.observedAt(),
            row.key(),
            Math.toIntExact(row.views()),
            Math.toIntExact(row.visitors()));
      else
        traffic.insertPath(
            repository,
            date,
            snapshot.observedAt(),
            row.key(),
            row.title(),
            Math.toIntExact(row.views()),
            Math.toIntExact(row.visitors()),
            paths.isServicePath(row.key()));
    }
    return date;
  }
}
