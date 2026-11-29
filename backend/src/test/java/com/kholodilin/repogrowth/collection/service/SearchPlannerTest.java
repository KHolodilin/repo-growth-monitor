package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.common.api.ApiException;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Local search planning has no worker any more, so every entry point must fail closed. */
class SearchPlannerTest {

  private static final String MESSAGE = "Collector orchestration is required";

  private final LocalDate date = LocalDate.of(2026, 10, 20);
  private SearchPlanner planner;

  @BeforeEach
  void setUp() {
    planner = new SearchPlanner();
  }

  @Test
  void planAllRefusesToQueueLocalRuns() {
    assertThatThrownBy(() -> planner.planAll(date))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
    assertThatThrownBy(() -> planner.planAll(date, true))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
  }

  @Test
  void planRepositoryRefusesToQueueLocalRuns() {
    assertThatThrownBy(() -> planner.planRepository(13L, date))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
  }

  @Test
  void planQueryRefusesToQueueALocalRun() {
    assertThatThrownBy(() -> planner.planQuery(5L, 13L, date))
        .isInstanceOf(ApiException.class)
        .hasMessage(MESSAGE);
  }
}
