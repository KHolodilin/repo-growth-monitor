package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.CollectJoinCompatibility.Key;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * IT10-shaped: manual Collect on a new business date or revision must not join an expired ACTIVE
 * shell from another day/revision.
 */
class CollectJoinManualITTest {

  @Test
  void healthySameDayJoinsButStaleRevisionAndDateDoNot() {
    Key healthy = new Key(LocalDate.parse("2026-12-15"), 2L, "repo|9");
    Key same = new Key(LocalDate.parse("2026-12-15"), 2L, "repo|9");
    Key newRevision = new Key(LocalDate.parse("2026-12-15"), 3L, "repo|9");
    Key newDay = new Key(LocalDate.parse("2026-12-16"), 2L, "repo|9");

    assertThat(CollectJoinCompatibility.mayJoin(healthy, same)).isTrue();
    assertThat(CollectJoinCompatibility.mayJoin(healthy, newRevision)).isFalse();
    assertThat(CollectJoinCompatibility.mayJoin(healthy, newDay)).isFalse();
  }
}
