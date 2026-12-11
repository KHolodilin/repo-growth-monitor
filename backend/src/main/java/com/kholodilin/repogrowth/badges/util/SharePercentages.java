package com.kholodilin.repogrowth.badges.util;

import java.math.BigInteger;
import java.util.List;

/**
 * Stable percent rounding for share legends. Hundredths of a percent are allocated across the whole
 * distribution (largest remainder), so a language keeps the same displayed value regardless of how
 * many rows are shown, and the tail "Other" is the sum of already rounded values.
 */
public final class SharePercentages {
  public static final int WHOLE = 10_000;

  private static final BigInteger WHOLE_BIG = BigInteger.valueOf(WHOLE);

  private SharePercentages() {}

  /**
   * Allocates {@value #WHOLE} hundredths across {@code amounts}. Ties go to the earlier index.
   * Returns zeros when the total is not positive.
   */
  public static int[] hundredths(List<BigInteger> amounts) {
    int[] out = new int[amounts.size()];
    BigInteger total = amounts.stream().reduce(BigInteger.ZERO, BigInteger::add);
    if (total.signum() <= 0) {
      return out;
    }
    BigInteger[] remainders = new BigInteger[out.length];
    int allocated = 0;
    for (int i = 0; i < out.length; i++) {
      BigInteger[] divided = amounts.get(i).multiply(WHOLE_BIG).divideAndRemainder(total);
      out[i] = divided[0].intValueExact();
      remainders[i] = divided[1];
      allocated += out[i];
    }
    int deficit = WHOLE - allocated;
    boolean[] granted = new boolean[out.length];
    for (int step = 0; step < deficit; step++) {
      int best = -1;
      for (int i = 0; i < out.length; i++) {
        if (!granted[i] && (best < 0 || remainders[i].compareTo(remainders[best]) > 0)) {
          best = i;
        }
      }
      granted[best] = true;
      out[best]++;
    }
    return out;
  }

  /** Percent label with up to two decimals; positive shares below 0.01% read {@code <0.01%}. */
  public static String format(int hundredths, boolean positiveAmount) {
    if (hundredths <= 0) {
      return positiveAmount ? "<0.01%" : "0%";
    }
    int whole = hundredths / 100;
    int fraction = hundredths % 100;
    if (fraction == 0) {
      return whole + "%";
    }
    String digits = fraction < 10 ? "0" + fraction : Integer.toString(fraction);
    if (digits.endsWith("0")) {
      digits = digits.substring(0, 1);
    }
    return whole + "." + digits + "%";
  }
}
