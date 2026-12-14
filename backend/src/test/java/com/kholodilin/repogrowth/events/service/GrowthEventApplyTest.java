package com.kholodilin.repogrowth.events.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.ContributorObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.IssueObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.PullObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ReadmeObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ReleaseObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.SocialPreviewObservation;
import com.kholodilin.repogrowth.events.model.GrowthEventCatalog;
import com.kholodilin.repogrowth.events.model.GrowthEventSetting;
import com.kholodilin.repogrowth.events.model.GrowthEventState;
import com.kholodilin.repogrowth.events.repository.GrowthEventJdbcRepository;
import com.kholodilin.repogrowth.events.repository.GrowthEventSettingJdbcRepository;
import com.kholodilin.repogrowth.events.repository.GrowthEventStateJdbcRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GrowthEventApplyTest {
  private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

  private GrowthEventStateJdbcRepository eventState;
  private GrowthEventJdbcRepository events;
  private GrowthEventSettingJdbcRepository settings;
  private GrowthEventApply apply;

  @BeforeEach
  void setUp() {
    eventState = mock(GrowthEventStateJdbcRepository.class);
    events = mock(GrowthEventJdbcRepository.class);
    settings = mock(GrowthEventSettingJdbcRepository.class);
    apply = new GrowthEventApply(eventState, events, settings, JsonMapper.builder().build());
    when(eventState.find(7L)).thenReturn(GrowthEventState.empty());
  }

  @Test
  void ensureDefaultsDelegatesToSettingsStore() {
    when(settings.ensureDefaults(7L))
        .thenReturn(List.of(new GrowthEventSetting(7L, "RELEASE", true, NOW, NOW)));
    apply.ensureDefaults(7L);
    verify(settings).ensureDefaults(7L);
  }

  @Test
  void applyMapsActivityObservationsAndPullsBackdatedMetadataEvents() {
    when(eventState.find(7L)).thenReturn(initializedState());
    Snapshot snapshot = populatedSnapshot(true);
    apply.apply(
        7L,
        "{\"growthEventSettings\":{\"README_SIGNIFICANTLY_CHANGED\":true,\"DESCRIPTION_CHANGED\":true,\"TOPICS_CHANGED\":true,\"HOMEPAGE_CHANGED\":true}}",
        "acme",
        snapshot);

    verify(events, org.mockito.Mockito.atLeastOnce()).insertIgnore(eq(7L), any());
    verify(events)
        .pullEventAtBack(
            7L,
            GrowthEventCatalog.README_SIGNIFICANTLY_CHANGED,
            Instant.parse("2026-11-30T08:00:00Z"));
    verify(events).pullEventAtBack(7L, GrowthEventCatalog.DESCRIPTION_CHANGED, NOW);
    verify(events).pullEventAtBack(7L, GrowthEventCatalog.TOPICS_CHANGED, NOW);
    verify(events).pullEventAtBack(7L, GrowthEventCatalog.HOMEPAGE_CHANGED, NOW);
    verify(eventState).upsert(eq(7L), any());
  }

  @Test
  void applySkipsMetadataBackfillWhenReadmeAndUpdatedAtAreAbsent() {
    Snapshot snapshot = populatedSnapshot(false);
    apply.apply(7L, "{\"growthEventSettings\":{}}", "acme", snapshot);
    verify(events, org.mockito.Mockito.never()).pullEventAtBack(anyLong(), any(), any());
    verify(eventState).upsert(eq(7L), any());
  }

  private static Snapshot populatedSnapshot(boolean withDates) {
    Instant updated = withDates ? NOW : null;
    Instant readmeAt = withDates ? Instant.parse("2026-11-30T08:00:00Z") : null;
    RepositoryObservation remote =
        new RepositoryObservation(
            "99",
            "demo",
            "acme/demo",
            "desc",
            false,
            "PUBLIC",
            "main",
            "Java",
            false,
            false,
            10L,
            2L,
            1L,
            0L,
            "https://github.com/acme/demo",
            Instant.parse("2026-01-01T00:00:00Z"),
            updated,
            NOW,
            null,
            List.of("java"),
            "https://demo.example",
            "MIT");
    return new Snapshot(
        NOW,
        true,
        Map.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        null,
        null,
        remote,
        List.of(),
        withDates ? new ReadmeObservation("README.md", "sha", "# Demo") : null,
        null,
        null,
        null,
        false,
        false,
        false,
        withDates ? new SocialPreviewObservation(true, "https://og") : null,
        List.of(
            new IssueObservation(
                1L, "Help", "open", "https://issue", NOW, "alice", "User", false, true),
            new IssueObservation(
                2L, "Anon", "open", "https://issue2", NOW, null, null, false, false)),
        List.of(
            new PullObservation(3L, "PR", "https://pr", NOW, NOW, "bob", "User", true),
            new PullObservation(4L, "PR2", "https://pr2", NOW, null, null, null, false)),
        List.of(new ReleaseObservation(5L, false, "v1", "v1", "https://rel", NOW, NOW)),
        List.of(new ContributorObservation("alice", "User")),
        readmeAt,
        true,
        0,
        List.of(),
        null,
        null);
  }

  private static GrowthEventState initializedState() {
    return new GrowthEventState(
        true,
        "old readme",
        "old-sha",
        "old desc",
        List.of("old"),
        "https://old.example",
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        1,
        0,
        0,
        false,
        false,
        List.of(),
        List.of(),
        List.of(),
        false,
        null);
  }
}
