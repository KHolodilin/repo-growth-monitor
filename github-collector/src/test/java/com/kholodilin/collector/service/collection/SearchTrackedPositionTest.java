package com.kholodilin.collector.service.collection;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.github.SearchObservation;
import java.util.List;
import org.junit.jupiter.api.Test;

/** U24 — shared search page yields individual tracked positions. */
class SearchTrackedPositionTest {
  @Test
  void recomputesPositionPerTrackedId() {
    SearchObservation page =
        new SearchObservation(
            3,
            false,
            List.of(hit("10"), hit("20"), hit("30")),
            2,
            true);
    assertThat(SearchTaskCollector.withTrackedPosition(page, "10").trackedPosition()).isEqualTo(1);
    assertThat(SearchTaskCollector.withTrackedPosition(page, "30").trackedPosition()).isEqualTo(3);
    assertThat(SearchTaskCollector.withTrackedPosition(page, "999").trackedPosition()).isNull();
  }

  private static SearchObservation.Hit hit(String id) {
    return new SearchObservation.Hit(
        id, "o/r" + id, "o", 1, 0, "Java", null, null, null, null, null, true);
  }
}
