package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.idempotency.ExecutionResult;
import com.kholodilin.idempotency.IdempotencyCall;
import com.kholodilin.idempotency.IdempotencyService;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.ProfileBadgeConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
    ArgumentCaptor<String> publicId = ArgumentCaptor.forClass(String.class);
    when(badges.insert(
            publicId.capture(),
            eq(1L),
            isNull(),
            isNull(),
            eq(BadgeType.PROFILE),
            eq(BadgeTheme.LIGHT),
            eq("30d"),
            anyString(),
            eq(true)))
        .thenAnswer(inv -> {
          String id = inv.getArgument(0);
          return new BadgeRecord(
              5L,
              id,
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
        });
    BadgeRecord created =
        management.create(
            1L, 7L, null, BadgeType.PROFILE, BadgeTheme.LIGHT, Period.D30, null, config, null);
    assertThat(publicId.getValue()).hasSize(24).matches("[0-9a-f]{24}");
    assertThat(created.publicId()).isEqualTo(publicId.getValue());
    when(badges.listByOwner(1L)).thenReturn(List.of(created));
    assertThat(management.list(1L)).containsExactly(created);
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
    BadgeRecord idempotent =
        management.create(
            1L, 7L, "idem-1", BadgeType.PROFILE, BadgeTheme.LIGHT, Period.D30, null, config, null);
    assertThat(idempotent.publicId()).hasSize(24).matches("[0-9a-f]{24}");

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
  void validationFailureNeverPersists() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    IdempotencyService idempotency = mock(IdempotencyService.class);
    BadgeManagementService management =
        new BadgeManagementService(badges, codec, validator, idempotency);
    ProfileBadgeConfig config = ProfileBadgeConfig.defaults();
    doThrow(ApiException.validation("bad config"))
        .when(validator)
        .validate(BadgeType.PROFILE, config, 1L, null, Period.D30);

    assertThatThrownBy(() ->
            management.create(
                1L, 7L, null, BadgeType.PROFILE, BadgeTheme.LIGHT, Period.D30, null, config, null))
        .isInstanceOf(ApiException.class);
    verify(badges, never())
        .insert(
            anyString(),
            anyLong(),
            nullable(Long.class),
            nullable(Long.class),
            any(),
            any(),
            anyString(),
            anyString(),
            anyBoolean());
  }

  @Test
  void publicationTogglesBadgeWithCacheInvalidation() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeAnalyticsJdbcRepository analytics = mock(BadgeAnalyticsJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    BadgePublicCacheInvalidator caches = mock(BadgePublicCacheInvalidator.class);
    BadgePublicationService publication =
        new BadgePublicationService(badges, analytics, codec, validator, caches);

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
    verify(caches).afterCommit(List.of("abc"));

    when(badges.findById(9L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> publication.setPublished(9L, true)).isInstanceOf(ApiException.class);
  }

  @Test
  void manualRepublishRevalidatesTypedConfiguration() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeAnalyticsJdbcRepository analytics = mock(BadgeAnalyticsJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    BadgePublicCacheInvalidator caches = mock(BadgePublicCacheInvalidator.class);
    BadgePublicationService publication =
        new BadgePublicationService(badges, analytics, codec, validator, caches);
    ProfileBadgeConfig config = ProfileBadgeConfig.defaults();
    BadgeRecord unpublished =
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
            false,
            2L,
            0L,
            0L,
            Instant.EPOCH,
            Instant.EPOCH);
    BadgeRecord published =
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
            3L,
            0L,
            0L,
            Instant.EPOCH,
            Instant.EPOCH);
    when(badges.findById(5L)).thenReturn(Optional.of(unpublished));
    when(badges.setPublished(5L, true)).thenReturn(Optional.of(published));

    assertThat(publication.setPublished(5L, true)).isEqualTo(published);

    verify(validator).validate(BadgeType.PROFILE, config, 1L, null, Period.D30);
    verify(caches).afterCommit(List.of("abc"));
  }

  @Test
  void deleteBadgeHardRemovesRowsAndInvalidatesCache() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeAnalyticsJdbcRepository analytics = mock(BadgeAnalyticsJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    BadgePublicCacheInvalidator caches = mock(BadgePublicCacheInvalidator.class);
    BadgePublicationService publication =
        new BadgePublicationService(badges, analytics, codec, validator, caches);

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
    verify(caches).afterCommit(List.of("abc"));

    when(badges.findById(6L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> publication.deleteBadge(6L)).isInstanceOf(ApiException.class);

    when(badges.findById(7L)).thenReturn(Optional.of(standalone));
    when(badges.deleteById(7L)).thenReturn(false);
    assertThatThrownBy(() -> publication.deleteBadge(7L)).isInstanceOf(ApiException.class);
  }
}
