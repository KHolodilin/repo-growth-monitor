package com.kholodilin.repogrowth.common.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;

/** JDBC time conversions for repositories only. */
public final class SqlTime {

  private SqlTime() {}

  public static Timestamp ts(Instant instant) {
    return instant == null ? null : Timestamp.from(instant);
  }

  public static Instant instant(Timestamp timestamp) {
    return timestamp == null ? null : timestamp.toInstant();
  }

  public static Instant instant(Object value) {
    if (value == null) return null;
    if (value instanceof Instant instant) return instant;
    if (value instanceof Timestamp timestamp) return timestamp.toInstant();
    throw new IllegalStateException("Unexpected instant type: " + value.getClass().getName());
  }

  public static LocalDate localDate(Object value) {
    if (value == null) return null;
    if (value instanceof LocalDate local) return local;
    if (value instanceof java.sql.Date sql) return sql.toLocalDate();
    if (value instanceof Timestamp timestamp) return timestamp.toLocalDateTime().toLocalDate();
    throw new IllegalStateException("Unexpected date type: " + value.getClass().getName());
  }
}
