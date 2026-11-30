package com.kholodilin.repogrowth.badges.service;

import com.kholodilin.idempotency.ExecutionResult;
import com.kholodilin.idempotency.IdempotencyService;
import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeKitBlock;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.BadgeKitConfig;
import com.kholodilin.repogrowth.badges.model.config.PortfolioGrowthConfig;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.TopRepositoriesConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeKitJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.api.ScopedIdempotency;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BadgeKitService {
  private final BadgeKitJdbcRepository kits;
  private final BadgeJdbcRepository badges;
  private final BadgeConfigCodec codec;
  private final BadgeConfigValidator validator;
  private final IdempotencyService idempotency;

  public BadgeKitService(
      BadgeKitJdbcRepository kits,
      BadgeJdbcRepository badges,
      BadgeConfigCodec codec,
      BadgeConfigValidator validator,
      @Qualifier("rgmIdempotency") IdempotencyService idempotency) {
    this.kits = kits;
    this.badges = badges;
    this.codec = codec;
    this.validator = validator;
    this.idempotency = idempotency;
  }

  public BadgeKitRecord get(long kitId) {
    return kits.findById(kitId).orElseThrow(() -> ApiException.notFound("Badge kit not found"));
  }

  public List<BadgeKitBlock> blocks(long kitId) {
    return kits.listBlocks(kitId);
  }

  public List<BadgeRecord> badges(long kitId) {
    return badges.listByKit(kitId);
  }

  public BadgeKitConfig configOf(BadgeKitRecord kit) {
    return codec.readKit(kit.configJson());
  }

  @Transactional
  public BadgeKitRecord create(
      long ownerId,
      long actorId,
      String idempotencyKey,
      BadgeTheme theme,
      Period period,
      Long trafficRepositoryId,
      BadgeKitConfig kitConfig) {
    BadgeKitConfig config = kitConfig == null ? BadgeKitConfig.defaults() : kitConfig;
    validator.requireTheme(theme.name());
    validator.requirePeriod(BadgePeriods.wire(period));
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      return createKit(ownerId, theme, period, trafficRepositoryId, config);
    }
    String scoped = ScopedIdempotency.key("user:" + actorId, idempotencyKey);
    return idempotency
        .operation("CREATE_BADGE_KIT")
        .key(scoped)
        .request(
            Map.of(
                "ownerId",
                ownerId,
                "theme",
                theme.name(),
                "period",
                BadgePeriods.wire(period),
                "config",
                codec.writeKit(config)))
        .execute(
            BadgeKitRecord.class,
            () ->
                ExecutionResult.success(
                    createKit(ownerId, theme, period, trafficRepositoryId, config)))
        .valueOrThrow();
  }

  @Transactional
  public BadgeKitRecord update(
      long kitId,
      long expectedVersion,
      BadgeTheme theme,
      Period period,
      BadgeKitConfig kitConfig,
      List<BadgeKitBlock> blockUpdates) {
    get(kitId);
    BadgeKitRecord updated =
        kits.update(
                kitId,
                expectedVersion,
                theme,
                BadgePeriods.wire(period),
                codec.writeKit(kitConfig == null ? BadgeKitConfig.defaults() : kitConfig))
            .orElseThrow(() -> ApiException.validation("Badge kit version conflict"));
    if (blockUpdates != null) {
      for (BadgeKitBlock block : blockUpdates) {
        kits.setBlockEnabled(kitId, block.badgeId(), block.enabled());
      }
    }
    return updated;
  }

  private BadgeKitRecord createKit(
      long ownerId,
      BadgeTheme theme,
      Period period,
      Long trafficRepositoryId,
      BadgeKitConfig config) {
    BadgeKitRecord kit =
        kits.insert(
            PublicIdGenerator.next(),
            ownerId,
            theme,
            BadgePeriods.wire(period),
            codec.writeKit(config),
            true);
    int order = 0;
    List<CreatedBlock> created = new ArrayList<>();
    if (config.includeCompactProfile()) {
      created.add(
          createBlock(
              ownerId,
              kit.id(),
              BadgeType.PROFILE,
              theme,
              period,
              null,
              new ProfileBadgeConfig(
                  BadgeFormat.COMPACT,
                  List.of(BadgeMetric.STARS, BadgeMetric.FORKS, BadgeMetric.PROFILE_VIEWS),
                  false,
                  false,
                  true,
                  config.showOwner()),
              order++,
              true));
    }
    if (config.includeRepositoryTraffic()) {
      // Kit traffic is owner/portfolio aggregate by default. Optional trafficRepositoryId keeps a
      // single-repo traffic card when an explicit repository is supplied.
      if (trafficRepositoryId == null) {
        created.add(
            createBlock(
                ownerId,
                kit.id(),
                BadgeType.PROFILE,
                theme,
                period,
                null,
                new ProfileBadgeConfig(
                    BadgeFormat.STATISTICS_CARD,
                    List.of(BadgeMetric.VIEWS, BadgeMetric.VISITORS, BadgeMetric.UNIQUE_CLONERS),
                    true,
                    true,
                    false,
                    config.showOwner()),
                order++,
                true));
      } else {
        created.add(
            createBlock(
                ownerId,
                kit.id(),
                BadgeType.REPOSITORY,
                theme,
                period,
                trafficRepositoryId,
                new RepositoryBadgeConfig(
                    BadgeFormat.STATISTICS_CARD,
                    List.of(BadgeMetric.VIEWS, BadgeMetric.VISITORS, BadgeMetric.UNIQUE_CLONERS),
                    true,
                    true,
                    config.showOwner()),
                order++,
                true));
      }
    }
    if (config.includePortfolioGrowth()) {
      created.add(
          createBlock(
              ownerId,
              kit.id(),
              BadgeType.PORTFOLIO_GROWTH,
              theme,
              period,
              null,
              PortfolioGrowthConfig.defaults(),
              order++,
              true));
    }
    if (config.includeTopRepositories()) {
      created.add(
          createBlock(
              ownerId,
              kit.id(),
              BadgeType.TOP_REPOSITORIES,
              theme,
              period,
              null,
              TopRepositoriesConfig.defaults(),
              order++,
              true));
    }
    for (CreatedBlock block : created) {
      kits.insertBlock(kit.id(), block.badge().id(), block.sortOrder(), block.enabled());
    }
    return kit;
  }

  private CreatedBlock createBlock(
      long ownerId,
      long kitId,
      BadgeType type,
      BadgeTheme theme,
      Period period,
      Long repositoryId,
      BadgeConfig config,
      int sortOrder,
      boolean enabled) {
    validator.validate(type, config, ownerId, repositoryId, period);
    BadgeRecord badge =
        badges.insert(
            PublicIdGenerator.next(),
            ownerId,
            repositoryId,
            kitId,
            type,
            theme,
            BadgePeriods.wire(period),
            codec.write(config),
            true);
    return new CreatedBlock(badge, sortOrder, enabled);
  }

  private record CreatedBlock(BadgeRecord badge, int sortOrder, boolean enabled) {}
}
