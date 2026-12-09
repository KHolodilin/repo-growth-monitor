package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeLoadTracker;
import com.kholodilin.repogrowth.badges.util.BadgeConfigCodec;
import io.github.bucket4j.Bucket;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Shared collaborators for public badge image/widget rendering. */
@RequiredArgsConstructor
@Service
public class BadgePublicRenderDependencies {
  private final BadgeJdbcRepository badges;
  private final BadgeConfigCodec codec;
  private final BadgeConfigValidator validator;
  private final BadgeMetricsSnapshotService snapshots;
  private final BadgeRenderModelFactory models;
  private final BadgeLoadTracker loadTracker;
  private final Bucket badgesPublicRateLimit;

  public BadgeJdbcRepository badges() {
    return badges;
  }

  public BadgeConfigCodec codec() {
    return codec;
  }

  public BadgeConfigValidator validator() {
    return validator;
  }

  public BadgeMetricsSnapshotService snapshots() {
    return snapshots;
  }

  public BadgeRenderModelFactory models() {
    return models;
  }

  public BadgeLoadTracker loadTracker() {
    return loadTracker;
  }

  public Bucket badgesPublicRateLimit() {
    return badgesPublicRateLimit;
  }
}
