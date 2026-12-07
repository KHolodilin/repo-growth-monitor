package com.kholodilin.repogrowth.events.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.service.PlanningWindow;
import com.kholodilin.repogrowth.events.model.GrowthEvent;
import com.kholodilin.repogrowth.events.model.GrowthEventCatalog;
import com.kholodilin.repogrowth.events.model.GrowthEventSetting;
import com.kholodilin.repogrowth.events.repository.GrowthEventJdbcRepository;
import com.kholodilin.repogrowth.events.repository.GrowthEventSettingJdbcRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GrowthEventServiceTest {
  private static final Instant AT = Instant.parse("2026-06-01T12:00:00Z");
  GrowthEventJdbcRepository events;
  GrowthEventService service;

  @BeforeEach
  void setUp() {
    RepositoryService repositories = mock(RepositoryService.class);
    events = mock(GrowthEventJdbcRepository.class);
    GrowthEventSettingJdbcRepository settings = mock(GrowthEventSettingJdbcRepository.class);
    PlanningWindow planning = mock(PlanningWindow.class);
    service = new GrowthEventService(repositories, events, settings, planning);
    when(repositories.get(42L)).thenReturn(sampleRepo());
    when(planning.businessDate()).thenReturn(LocalDate.parse("2026-06-01"));
    when(settings.ensureDefaults(42L))
        .thenReturn(
            List.of(
                new GrowthEventSetting(42L, GrowthEventCatalog.RELEASE_PUBLISHED, true, AT, AT)));
  }

  @Test
  void crudAndSettings() {
    GrowthEvent manual = manual();
    when(events.findById(1L)).thenReturn(Optional.of(manual));
    assertThat(service.get(1L)).isEqualTo(manual);
    when(events.findInPeriod(eq(42L), any(), any())).thenReturn(List.of(manual));
    assertThat(service.list(42L, "30d")).containsExactly(manual);
    when(events.insertManual(
            eq(42L),
            eq(AT),
            anyString(),
            eq(GrowthEventCatalog.CUSTOM),
            eq("T"),
            isNull(),
            isNull()))
        .thenReturn(manual);
    assertThat(service.createManual(42L, GrowthEventCatalog.CUSTOM, AT, "T", null, null))
        .isEqualTo(manual);
    GrowthEvent auto =
        new GrowthEvent(
            2L,
            42L,
            AT,
            GrowthEventCatalog.CATEGORY_RELEASE,
            GrowthEventCatalog.RELEASE_PUBLISHED,
            "R",
            null,
            null,
            GrowthEventCatalog.SOURCE_GITHUB,
            null,
            AT,
            AT);
    when(events.findById(2L)).thenReturn(Optional.of(auto));
    assertThatThrownBy(
            () -> service.updateManual(2L, GrowthEventCatalog.CUSTOM, AT, "x", null, null))
        .isInstanceOf(ApiException.class);
    when(events.findById(3L)).thenReturn(Optional.of(manual));
    when(events.updateManual(
            eq(3L),
            eq(AT),
            eq(GrowthEventCatalog.CUSTOM),
            anyString(),
            eq("Title"),
            isNull(),
            isNull()))
        .thenReturn(Optional.of(manual));
    assertThat(service.updateManual(3L, null, null, null, null, null)).isEqualTo(manual);
    service.deleteManual(3L);
    verify(events).deleteManual(3L);
  }

  private static Repository sampleRepo() {
    return new Repository(
        42L, 1L, 1L, "r", "a/r", "d", "PUBLIC", "main", "Java", false, false, 1, 1, 1, 0, 0, true,
        AT, AT, AT, AT, AT, AT, AT, AT);
  }

  private static GrowthEvent manual() {
    return new GrowthEvent(
        1L,
        42L,
        AT,
        GrowthEventCatalog.CATEGORY_PROMOTION,
        GrowthEventCatalog.CUSTOM,
        "Title",
        null,
        null,
        GrowthEventCatalog.SOURCE_MANUAL,
        null,
        AT,
        AT);
  }
}
