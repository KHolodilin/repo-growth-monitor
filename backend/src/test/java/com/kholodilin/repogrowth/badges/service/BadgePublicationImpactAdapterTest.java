package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.badges.model.BadgeFormat;
import com.kholodilin.repogrowth.badges.model.BadgeMetric;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.model.config.RepositoryBadgeConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.model.period.Period;
import com.kholodilin.repogrowth.common.service.BadgePublicationImpact;
import com.kholodilin.repogrowth.common.service.BadgePublicationImpact.Confirmation;
import com.kholodilin.repogrowth.common.service.BadgePublicationImpact.Policy;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BadgePublicationImpactAdapterTest {
  private BadgeJdbcRepository badges;
  private BadgeConfigCodec codec;
  private RepositoryService repositories;
  private BadgePublicCacheInvalidator caches;
  private BadgePublicationImpactAdapter adapter;

  @BeforeEach
  void setUp() {
    badges = mock(BadgeJdbcRepository.class);
    codec = new BadgeConfigCodec(JsonMapper.builder().build());
    repositories = mock(RepositoryService.class);
    caches = mock(BadgePublicCacheInvalidator.class);
    adapter =
        new BadgePublicationImpactAdapter(
            badges,
            codec,
            new BadgePublicationDependencyResolver(repositories),
            repositories,
            caches,
            JsonMapper.builder().build());
    when(repositories.get(10L)).thenReturn(repository());
  }

  @Test
  void findsPublishedOwnerAndKitBadgesFromTypedConfigs() {
    BadgeRecord direct =
        badge(
            1L,
            null,
            BadgeType.REPOSITORY,
            10L,
            codec.write(
                new RepositoryBadgeConfig(
                    BadgeFormat.COMPACT,
                    List.of(BadgeMetric.STARS, BadgeMetric.VIEWS),
                    false,
                    false,
                    true),
                "Direct traffic"));
    BadgeRecord kit =
        badge(
            2L,
            55L,
            BadgeType.PROFILE,
            null,
            codec.write(
                new ProfileBadgeConfig(
                    BadgeFormat.COMPACT,
                    List.of(BadgeMetric.VIEWS, BadgeMetric.PROFILE_VIEWS),
                    false,
                    false,
                    true,
                    true),
                "Kit aggregate"));
    when(badges.listPublishedByOwner(1L, true)).thenReturn(List.of(direct, kit));

    Policy current = new Policy(true, true, true, true, true, true);
    Policy proposed = new Policy(true, false, true, true, true, true);
    assertThat(adapter.findAffected(1L, 10L, current, proposed, true))
        .extracting(affected -> affected.name() + ":" + affected.reasons())
        .containsExactly(
            "Direct traffic:[" + BadgePublicationImpact.Module.TRAFFIC + "]",
            "Kit aggregate:[" + BadgePublicationImpact.Module.TRAFFIC + "]");
    verify(badges).lockOwner(1L);
  }

  @Test
  void unpublishesByVersionAuditsAndInvalidatesAfterCommit() {
    BadgeRecord before = badge(1L, 55L, BadgeType.PROFILE, null, "{}");
    BadgeRecord after =
        new BadgeRecord(
            before.id(),
            before.publicId(),
            before.ownerId(),
            before.repositoryId(),
            before.kitId(),
            before.badgeType(),
            before.theme(),
            before.period(),
            before.configJson(),
            false,
            before.version() + 1,
            before.loadCount(),
            before.clickCount(),
            before.createdAt(),
            before.updatedAt());
    when(badges.findById(1L)).thenReturn(Optional.of(before));
    when(badges.unpublish(1L, 3L)).thenReturn(Optional.of(after));

    adapter.unpublish(List.of(new Confirmation(1L, 3L)), 7L, "change-1");

    verify(badges)
        .insertPublicationAudit(
            eq(7L),
            eq(1L),
            contains("\"published\":true"),
            contains("\"published\":false"),
            eq("change-1"));
    verify(caches).afterCommit(List.of("badge-1"));
  }

  private static BadgeRecord badge(
      long id, Long kitId, BadgeType type, Long repositoryId, String config) {
    return new BadgeRecord(
        id,
        "badge-" + id,
        1L,
        repositoryId,
        kitId,
        type,
        BadgeTheme.LIGHT,
        Period.D30,
        config,
        true,
        3L,
        9L,
        4L,
        Instant.EPOCH,
        Instant.EPOCH);
  }

  private static Repository repository() {
    return new Repository(
        10L,
        10L,
        1L,
        "repo",
        "owner/repo",
        "",
        "PUBLIC",
        "main",
        "Java",
        false,
        false,
        1,
        1,
        1,
        0,
        1,
        true,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        Instant.EPOCH,
        null,
        null,
        Instant.EPOCH,
        Instant.EPOCH);
  }
}
