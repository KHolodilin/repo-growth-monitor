package com.kholodilin.repogrowth.badges.service;


import com.kholodilin.repogrowth.badges.util.PublicIdGenerator;
import com.kholodilin.idempotency.ExecutionResult;
import com.kholodilin.idempotency.IdempotencyService;
import com.kholodilin.repogrowth.badges.model.BadgePeriods;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeConfig;
import com.kholodilin.repogrowth.badges.util.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.common.util.ScopedIdempotency;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BadgeManagementService {
  private final BadgeJdbcRepository badges;
  private final BadgeConfigCodec codec;
  private final BadgeConfigValidator validator;
  private final IdempotencyService idempotency;

  public BadgeManagementService(
      BadgeJdbcRepository badges,
      BadgeConfigCodec codec,
      BadgeConfigValidator validator,
      @Qualifier("rgmIdempotency") IdempotencyService idempotency) {
    this.badges = badges;
    this.codec = codec;
    this.validator = validator;
    this.idempotency = idempotency;
  }

  public List<BadgeRecord> list(long ownerId) {
    return badges.listByOwner(ownerId);
  }

  public BadgeRecord get(long badgeId) {
    return badges.findById(badgeId).orElseThrow(() -> ApiException.notFound("Badge not found"));
  }

  @Transactional
  public BadgeRecord create(
      long ownerId,
      long actorId,
      String idempotencyKey,
      BadgeType type,
      BadgeTheme theme,
      Period period,
      Long repositoryId,
      BadgeConfig config,
      String name) {
    badges.lockOwner(ownerId);
    validator.validate(type, config, ownerId, repositoryId, period);
    String configJson = codec.write(config, name);
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      return insert(ownerId, type, theme, period, repositoryId, configJson);
    }
    String scoped = ScopedIdempotency.key("user:" + actorId, idempotencyKey);
    return idempotency
        .operation("CREATE_BADGE")
        .key(scoped)
        .request(
            Map.of(
                "ownerId",
                ownerId,
                "type",
                type.name(),
                "theme",
                theme.name(),
                "period",
                BadgePeriods.wire(period),
                "repositoryId",
                repositoryId == null ? "" : repositoryId.toString(),
                "config",
                configJson))
        .execute(
            BadgeRecord.class,
            () ->
                ExecutionResult.success(
                    insert(ownerId, type, theme, period, repositoryId, configJson)))
        .valueOrThrow();
  }

  @Transactional
  public BadgeRecord update(
      long badgeId,
      long expectedVersion,
      BadgeTheme theme,
      Period period,
      Long repositoryId,
      BadgeConfig config,
      String name) {
    BadgeRecord existing = get(badgeId);
    badges.lockOwner(existing.ownerId());
    existing = get(badgeId);
    validator.validate(existing.badgeType(), config, existing.ownerId(), repositoryId, period);
    return badges
        .update(
            badgeId,
            expectedVersion,
            theme,
            BadgePeriods.wire(period),
            codec.write(config, name),
            repositoryId)
        .orElseThrow(() -> ApiException.validation("Badge version conflict"));
  }

  public BadgeConfig configOf(BadgeRecord record) {
    return codec.read(record.badgeType(), record.configJson());
  }

  public String nameOf(BadgeRecord badge) {
    return codec.readName(badge.configJson());
  }

  private BadgeRecord insert(
      long ownerId,
      BadgeType type,
      BadgeTheme theme,
      Period period,
      Long repositoryId,
      String configJson) {
    return badges.insert(
        PublicIdGenerator.next(),
        ownerId,
        repositoryId,
        null,
        type,
        theme,
        BadgePeriods.wire(period),
        configJson,
        true);
  }
}
