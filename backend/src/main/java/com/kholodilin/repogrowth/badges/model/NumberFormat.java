package com.kholodilin.repogrowth.badges.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Compact numeric formatting for badge surfaces. */
public final class NumberFormat {
  private NumberFormat() {}

  public static String format(long value) {
    if (value < 0) {
      return "-" + format(-value);
    }
    if (value < 1_000) {
      return Long.toString(value);
    }
    if (value < 10_000) {
      return String.format(Locale.US, "%,d", value);
    }
    if (value < 1_000_000) {
      return trim(
              BigDecimal.valueOf(value).divide(BigDecimal.valueOf(1_000), 1, RoundingMode.HALF_UP))
          + "k";
    }
    return trim(
            BigDecimal.valueOf(value)
                .divide(BigDecimal.valueOf(1_000_000), 1, RoundingMode.HALF_UP))
        + "M";
  }

  public static String formatExact(long value) {
    return String.format(Locale.US, "%,d", value);
  }

  public static String formatChange(Long absolute) {
    if (absolute == null) {
      return "";
    }
    if (absolute > 0) {
      return "+" + format(absolute);
    }
    if (absolute < 0) {
      return format(absolute);
    }
    return "0";
  }

  private static String trim(BigDecimal value) {
    String plain = value.stripTrailingZeros().toPlainString();
    return plain.equals("0.0") ? "0" : plain;
  }
}
