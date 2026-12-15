package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.CollectJoinCompatibility.Key;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** U28 — join only compatible live Collect work. */
class CollectJoinCompatibilityTest {

  @Test
  void sameDateRevisionAndKeyMayJoin() {
    Key live = new Key(LocalDate.parse("2026-12-15"), 3L, "search|q");
    Key next = new Key(LocalDate.parse("2026-12-15"), 3L, "search|q");
    assertThat(CollectJoinCompatibility.mayJoin(live, next)).isTrue();
  }

  @Test
  void newBusinessDateDoesNotJoin() {
    Key live = new Key(LocalDate.parse("2026-12-15"), 3L, "search|q");
    Key next = new Key(LocalDate.parse("2026-12-16"), 3L, "search|q");
    assertThat(CollectJoinCompatibility.mayJoin(live, next)).isFalse();
  }

  @Test
  void changedRevisionDoesNotJoin() {
    Key live = new Key(LocalDate.parse("2026-12-15"), 3L, "search|q");
    Key next = new Key(LocalDate.parse("2026-12-15"), 4L, "search|q");
    assertThat(CollectJoinCompatibility.mayJoin(live, next)).isFalse();
  }

  @Test
  void differentObservationKeyDoesNotJoin() {
    Key live = new Key(LocalDate.parse("2026-12-15"), 3L, "search|q1");
    Key next = new Key(LocalDate.parse("2026-12-15"), 3L, "search|q2");
    assertThat(CollectJoinCompatibility.mayJoin(live, next)).isFalse();
  }
}
