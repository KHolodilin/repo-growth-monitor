package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.CollectionSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PlanningWindowTest {

  @Test
  void openInsideWindowAndClosedAfter() {
    CollectionSettings properties =
        new CollectionSettings(
            4,
            Duration.ofMinutes(5),
            new CollectionSettings.Planner(
                true,
                LocalTime.of(10, 0),
                LocalTime.of(18, 0),
                Duration.ofMinutes(10),
                Duration.ofHours(3)),
            true);
    AppSettings app = new AppSettings("UTC", null, null);
    Clock inside = Clock.fixed(Instant.parse("2026-08-27T12:00:00Z"), ZoneOffset.UTC);
    assertThat(new PlanningWindow(properties, inside, app).isOpen()).isTrue();
    Clock after = Clock.fixed(Instant.parse("2026-08-27T21:00:00Z"), ZoneOffset.UTC);
    assertThat(new PlanningWindow(properties, after, app).isOpen()).isFalse();
    Clock atEnd = Clock.fixed(Instant.parse("2026-08-27T18:00:00Z"), ZoneOffset.UTC);
    assertThat(new PlanningWindow(properties, atEnd, app).isOpen()).isFalse();

    PlanningWindow window =
        new PlanningWindow(properties, inside, new AppSettings("Europe/Moscow", null, null));
    assertThat(window.from()).isEqualTo(LocalTime.of(10, 0));
    assertThat(window.to()).isEqualTo(LocalTime.of(18, 0));
    assertThat(window.zoneId().getId()).isEqualTo("Europe/Moscow");
  }
}
