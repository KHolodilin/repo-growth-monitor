package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService;
import com.kholodilin.repogrowth.badges.service.render.BadgeRenderModelFactory;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeLoadTracker;
import io.github.bucket4j.Bucket;
import org.springframework.stereotype.Service;

/** Shared collaborators for public badge image/widget rendering. */
@Service
public class BadgePublicRenderDependencies {
  private final BadgeJdbcRepository badges;
  private final BadgeConfigCodec codec;
  private final BadgeConfigValidator validator;
  private final BadgeMetricsSnapshotService snapshots;
  private final BadgeRenderModelFactory models;
  private final BadgeLoadTracker loadTracker;
  private final Bucket badgesPublicRateLimit;

  public BadgePublicRenderDependencies(
      BadgeJdbcRepository badges,
      BadgeConfigCodec codec,
      BadgeConfigValidator validator,
      BadgeMetricsSnapshotService snapshots,
      BadgeRenderModelFactory models,
      BadgeLoadTracker loadTracker,
      Bucket badgesPublicRateLimit) {
    this.badges = badges;
    this.codec = codec;
    this.validator = validator;
    this.snapshots = snapshots;
    this.models = models;
    this.loadTracker = loadTracker;
    this.badgesPublicRateLimit = badgesPublicRateLimit;
  }

  public BadgeJdbcRepository badges() { return badges; }
  public BadgeConfigCodec codec() { return codec; }
  public BadgeConfigValidator validator() { return validator; }
  public BadgeMetricsSnapshotService snapshots() { return snapshots; }
  public BadgeRenderModelFactory models() { return models; }
  public BadgeLoadTracker loadTracker() { return loadTracker; }
  public Bucket badgesPublicRateLimit() { return badgesPublicRateLimit; }
}
