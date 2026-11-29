package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.idempotency.IdempotencyService;
import com.kholodilin.repogrowth.badges.model.BadgeKitRecord;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.BadgeKitConfig;
import com.kholodilin.repogrowth.badges.repository.BadgeConfigCodec;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.repository.BadgeKitJdbcRepository;
import com.kholodilin.repogrowth.common.model.period.Period;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BadgeKitServiceTest {
  @Test
  void createsDefaultBlocksInOneFlow() {
    BadgeKitJdbcRepository kits = mock(BadgeKitJdbcRepository.class);
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    IdempotencyService idempotency = mock(IdempotencyService.class);
    BadgeKitService service = new BadgeKitService(kits, badges, codec, validator, idempotency);

    BadgeKitRecord kit =
        new BadgeKitRecord(
            10L,
            "kit",
            1L,
            BadgeTheme.LIGHT,
            Period.D30,
            "{}",
            true,
            0,
            Instant.EPOCH,
            Instant.EPOCH);
    when(kits.insert(anyString(), eq(1L), eq(BadgeTheme.LIGHT), eq("30d"), anyString(), eq(true)))
        .thenReturn(kit);
    when(badges.insert(
            anyString(),
            eq(1L),
            any(),
            eq(10L),
            any(BadgeType.class),
            eq(BadgeTheme.LIGHT),
            eq("30d"),
            anyString(),
            eq(true)))
        .thenAnswer(invocation ->
            new BadgeRecord(
                100L + invocation.getArgument(4, BadgeType.class).ordinal(),
                invocation.getArgument(0),
                1L,
                invocation.getArgument(2),
                10L,
                invocation.getArgument(4),
                BadgeTheme.LIGHT,
                Period.D30,
                invocation.getArgument(7),
                true,
                0,
                0,
                0,
                Instant.EPOCH,
                Instant.EPOCH));

    BadgeKitRecord created =
        service.create(1L, 7L, null, BadgeTheme.LIGHT, Period.D30, 55L, BadgeKitConfig.defaults());
    assertThat(created.id()).isEqualTo(10L);
    verify(badges, times(4))
        .insert(
            anyString(),
            eq(1L),
            any(),
            eq(10L),
            any(BadgeType.class),
            eq(BadgeTheme.LIGHT),
            eq("30d"),
            anyString(),
            eq(true));
    verify(kits, times(4)).insertBlock(eq(10L), anyLong(), any(Integer.class), eq(true));
  }
}
