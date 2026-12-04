package com.kholodilin.repogrowth.common.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class SqlTimeTest {

  @Test
  void convertsTimestampInstantAndLocalDateShapes() {
    Instant instant = Instant.parse("2026-03-04T05:06:07Z");
    assertThat(SqlTime.ts(null)).isNull();
    assertThat(SqlTime.ts(instant)).isEqualTo(Timestamp.from(instant));
    assertThat(SqlTime.instant((Timestamp) null)).isNull();
    assertThat(SqlTime.instant(Timestamp.from(instant))).isEqualTo(instant);

    assertThat(SqlTime.instant((Object) null)).isNull();
    assertThat(SqlTime.instant(instant)).isEqualTo(instant);
    assertThat(SqlTime.instant(Timestamp.from(instant))).isEqualTo(instant);
    assertThatThrownBy(() -> SqlTime.instant("nope")).isInstanceOf(IllegalStateException.class);

    assertThat(SqlTime.localDate(null)).isNull();
    assertThat(SqlTime.localDate(LocalDate.of(2026, 3, 4))).isEqualTo(LocalDate.of(2026, 3, 4));
    assertThat(SqlTime.localDate(java.sql.Date.valueOf("2026-03-04")))
        .isEqualTo(LocalDate.of(2026, 3, 4));
    assertThat(SqlTime.localDate(Timestamp.from(instant))).isEqualTo(LocalDate.of(2026, 3, 4));
    assertThatThrownBy(() -> SqlTime.localDate(42)).isInstanceOf(IllegalStateException.class);
  }
}
