package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.idempotency.ExecutionResult;
import com.kholodilin.idempotency.IdempotencyCall;
import com.kholodilin.idempotency.IdempotencyService;
import com.kholodilin.repogrowth.badges.model.BadgeKitBlock;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeKitConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeKitJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BadgeKitServiceExtendedTest {
  @Test
  void getBlocksUpdateIdempotencyAndTrafficValidation() {
    BadgeKitJdbcRepository kits = mock(BadgeKitJdbcRepository.class);
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    IdempotencyService idempotency = mock(IdempotencyService.class);
    IdempotencyCall call = mock(IdempotencyCall.class);
    BadgeKitService service = new BadgeKitService(kits, badges, codec, validator, idempotency);

    BadgeKitRecord kit =
        new BadgeKitRecord(
            8L,
            "kit",
            1L,
            BadgeTheme.LIGHT,
            Period.D30,
            codec.writeKit(BadgeKitConfig.defaults()),
            true,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(kits.findById(8L)).thenReturn(Optional.of(kit));
    when(kits.findById(99L)).thenReturn(Optional.empty());
    when(kits.listBlocks(8L)).thenReturn(List.of(new BadgeKitBlock(8L, 5L, 0, true)));
    when(badges.listByKit(8L)).thenReturn(List.of());
    assertThat(service.get(8L)).isEqualTo(kit);
    assertThat(service.blocks(8L)).hasSize(1);
    assertThat(service.badges(8L)).isEmpty();
    assertThat(service.configOf(kit).includeCompactProfile()).isTrue();
    assertThatThrownBy(() -> service.get(99L)).isInstanceOf(ApiException.class);

    when(kits.update(eq(8L), eq(0L), eq(BadgeTheme.DARK), eq("7d"), anyString()))
        .thenReturn(Optional.of(kit));
    assertThat(
            service.update(
                8L,
                0L,
                BadgeTheme.DARK,
                Period.D7,
                BadgeKitConfig.defaults(),
                List.of(new BadgeKitBlock(8L, 5L, 0, false))))
        .isEqualTo(kit);
    verify(kits).setBlockEnabled(8L, 5L, false);
    when(kits.update(eq(8L), eq(1L), eq(BadgeTheme.DARK), eq("7d"), anyString()))
        .thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.update(8L, 1L, BadgeTheme.DARK, Period.D7, null, null))
        .isInstanceOf(ApiException.class);

    when(kits.insert(anyString(), eq(1L), eq(BadgeTheme.LIGHT), eq("30d"), anyString(), eq(true)))
        .thenReturn(kit);
    when(badges.insert(
            anyString(),
            eq(1L),
            eq(null),
            eq(8L),
            eq(BadgeType.PROFILE),
            eq(BadgeTheme.LIGHT),
            eq("30d"),
            anyString(),
            eq(true)))
        .thenAnswer(inv ->
            new BadgeRecord(
                200L,
                inv.getArgument(0),
                1L,
                null,
                8L,
                BadgeType.PROFILE,
                BadgeTheme.LIGHT,
                Period.D30,
                inv.getArgument(7),
                true,
                0,
                0,
                0,
                Instant.EPOCH,
                Instant.EPOCH));
    // Owner-scoped traffic block: no trafficRepositoryId required.
    assertThat(
            service.create(
                1L,
                7L,
                null,
                BadgeTheme.LIGHT,
                Period.D30,
                null,
                new BadgeKitConfig(false, true, false, false, true)))
        .isEqualTo(kit);

    when(kits.insert(anyString(), eq(1L), eq(BadgeTheme.LIGHT), eq("30d"), anyString(), eq(true)))
        .thenReturn(kit);
    when(badges.insert(
            anyString(),
            eq(1L),
            any(),
            eq(8L),
            any(BadgeType.class),
            eq(BadgeTheme.LIGHT),
            eq("30d"),
            anyString(),
            eq(true)))
        .thenAnswer(inv ->
            new BadgeRecord(
                100L,
                inv.getArgument(0),
                1L,
                inv.getArgument(2),
                8L,
                inv.getArgument(4),
                BadgeTheme.LIGHT,
                Period.D30,
                inv.getArgument(7),
                true,
                0,
                0,
                0,
                Instant.EPOCH,
                Instant.EPOCH));
    when(idempotency.operation("CREATE_BADGE_KIT")).thenReturn(call);
    when(call.key(anyString())).thenReturn(call);
    when(call.request(any())).thenReturn(call);
    doAnswer(
            inv -> {
              @SuppressWarnings("unchecked")
              Supplier<ExecutionResult<BadgeKitRecord>> supplier = inv.getArgument(1);
              return supplier.get();
            })
        .when(call)
        .execute(eq(BadgeKitRecord.class), any());
    assertThat(
            service.create(
                1L,
                7L,
                "idem-kit",
                BadgeTheme.LIGHT,
                Period.D30,
                55L,
                new BadgeKitConfig(true, true, false, false, true)))
        .isEqualTo(kit);
  }
}
