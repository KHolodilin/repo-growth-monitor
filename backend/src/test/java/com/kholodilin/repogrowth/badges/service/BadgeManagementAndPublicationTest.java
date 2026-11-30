package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.idempotency.ExecutionResult;
import com.kholodilin.idempotency.IdempotencyCall;
import com.kholodilin.idempotency.IdempotencyService;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeKitJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BadgeManagementAndPublicationTest {
  @Test
  void createWithAndWithoutIdempotencyAndUpdateConflict() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    IdempotencyService idempotency = mock(IdempotencyService.class);
    IdempotencyCall call = mock(IdempotencyCall.class);
    BadgeManagementService management =
        new BadgeManagementService(badges, codec, validator, idempotency);

    ProfileBadgeConfig config = ProfileBadgeConfig.defaults();
    BadgeRecord created =
        new BadgeRecord(
            5L,
            "abc",
            1L,
            null,
            null,
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            codec.write(config),
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.insert(
            anyString(),
            eq(1L),
            isNull(),
            isNull(),
            eq(BadgeType.PROFILE),
            eq(BadgeTheme.LIGHT),
            eq("30d"),
            anyString(),
            eq(true)))
        .thenReturn(created);
    when(badges.listByOwner(1L)).thenReturn(List.of(created));
    assertThat(management.list(1L)).containsExactly(created);
    assertThat(
            management.create(
                1L,
                7L,
                null,
                BadgeType.PROFILE,
                BadgeTheme.LIGHT,
                Period.D30,
                null,
                config,
                null))
        .isEqualTo(created);
    assertThat(management.configOf(created)).isInstanceOf(ProfileBadgeConfig.class);
    assertThat(management.nameOf(created)).isNull();

    when(idempotency.operation("CREATE_BADGE")).thenReturn(call);
    when(call.key(anyString())).thenReturn(call);
    when(call.request(any())).thenReturn(call);
    doAnswer(
            inv -> {
              Supplier<ExecutionResult<BadgeRecord>> supplier = inv.getArgument(1);
              return supplier.get();
            })
        .when(call)
        .execute(eq(BadgeRecord.class), any());
    assertThat(
            management.create(
                1L,
                7L,
                "idem-1",
                BadgeType.PROFILE,
                BadgeTheme.LIGHT,
                Period.D30,
                null,
                config,
                null))
        .isEqualTo(created);

    when(badges.findById(5L)).thenReturn(Optional.of(created));
    when(badges.update(eq(5L), eq(1L), eq(BadgeTheme.DARK), eq("7d"), anyString(), isNull()))
        .thenReturn(Optional.of(created));
    assertThat(management.update(5L, 1L, BadgeTheme.DARK, Period.D7, null, config, null))
        .isEqualTo(created);
    when(badges.update(eq(5L), eq(0L), eq(BadgeTheme.DARK), eq("7d"), anyString(), isNull()))
        .thenReturn(Optional.empty());
    assertThatThrownBy(
            () -> management.update(5L, 0L, BadgeTheme.DARK, Period.D7, null, config, null))
        .isInstanceOf(ApiException.class);
    when(badges.findById(99L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> management.get(99L)).isInstanceOf(ApiException.class);
  }

  @Test
  void publicationTogglesBadgeAndKitWithCacheInvalidation() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeKitJdbcRepository kits = mock(BadgeKitJdbcRepository.class);
    BadgeAnalyticsJdbcRepository analytics = mock(BadgeAnalyticsJdbcRepository.class);
    BadgeImageService images = mock(BadgeImageService.class);
    AtomicLong revision = new AtomicLong(1);
    BadgePublicationService publication =
        new BadgePublicationService(badges, kits, analytics, images, revision);

    BadgeRecord badge =
        new BadgeRecord(
            5L,
            "abc",
            1L,
            null,
            8L,
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findById(5L)).thenReturn(Optional.of(badge));
    when(badges.setPublished(5L, false)).thenReturn(Optional.of(badge));
    publication.setPublished(5L, false);
    verify(images).invalidatePublicId("abc");
    assertThat(revision.get()).isEqualTo(2L);

    BadgeKitRecord kit =
        new BadgeKitRecord(
            8L,
            "kit",
            1L,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(kits.findById(8L)).thenReturn(Optional.of(kit));
    when(kits.setPublished(8L, false)).thenReturn(Optional.of(kit));
    when(badges.listByKit(8L)).thenReturn(List.of(badge));
    publication.setKitPublished(8L, false);
    verify(badges).setPublishedForKit(8L, false);
    verify(images).invalidatePublicId("kit");
    assertThat(revision.get()).isEqualTo(3L);

    when(badges.findById(9L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> publication.setPublished(9L, true)).isInstanceOf(ApiException.class);
    when(kits.findById(9L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> publication.setKitPublished(9L, true))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void deleteBadgeAndKitHardRemovesRowsAndInvalidatesCache() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeKitJdbcRepository kits = mock(BadgeKitJdbcRepository.class);
    BadgeAnalyticsJdbcRepository analytics = mock(BadgeAnalyticsJdbcRepository.class);
    BadgeImageService images = mock(BadgeImageService.class);
    AtomicLong revision = new AtomicLong(1);
    BadgePublicationService publication =
        new BadgePublicationService(badges, kits, analytics, images, revision);

    BadgeRecord standalone =
        new BadgeRecord(
            5L,
            "abc",
            1L,
            null,
            null,
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findById(5L)).thenReturn(Optional.of(standalone));
    when(badges.deleteById(5L)).thenReturn(true);
    publication.deleteBadge(5L);
    verify(analytics).deleteForBadge(5L);
    verify(kits).deleteBlocksForBadge(5L);
    verify(images).invalidatePublicId("abc");
    assertThat(revision.get()).isEqualTo(2L);

    BadgeRecord member =
        new BadgeRecord(
            6L,
            "mem",
            1L,
            null,
            8L,
            BadgeType.PROFILE,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            0,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findById(6L)).thenReturn(Optional.of(member));
    assertThatThrownBy(() -> publication.deleteBadge(6L)).isInstanceOf(ApiException.class);

    BadgeKitRecord kit =
        new BadgeKitRecord(
            8L,
            "kit",
            1L,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(kits.findById(8L)).thenReturn(Optional.of(kit));
    when(badges.listByKit(8L)).thenReturn(List.of(member));
    when(kits.deleteById(8L)).thenReturn(true);
    when(badges.deleteById(6L)).thenReturn(true);
    publication.deleteKit(8L);
    verify(kits).deleteBlocks(8L);
    verify(analytics).deleteForBadge(6L);
    verify(images).invalidatePublicId("mem");
    verify(images).invalidatePublicId("kit");
    assertThat(revision.get()).isEqualTo(3L);
  }
}
