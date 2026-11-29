package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.common.api.ApiException;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CollectionPlannerTest {
  private static final String MESSAGE = "Collector orchestration is required";
  private CollectionPlanner planner;
  private final LocalDate date = LocalDate.of(2026, 10, 20);

  @BeforeEach
  void setUp() {
    planner = new CollectionPlanner();
  }

  @Test
  void everyEntryPointFailsClosed() {
    assertThatThrownBy(() -> planner.planAll(date))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
    assertThatThrownBy(() -> planner.planAll(date, true))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
    assertThatThrownBy(() -> planner.planRepository(1L, date))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
    assertThatThrownBy(() -> planner.planRepository(1L, date, true))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
    assertThatThrownBy(() -> planner.planRepository(1L, date, false, true))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
  }
}
