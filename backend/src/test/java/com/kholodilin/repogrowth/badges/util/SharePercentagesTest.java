package com.kholodilin.repogrowth.badges.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

class SharePercentagesTest {
  @Test
  void allocatesWholeHundredthsWithLargestRemainder() {
    int[] out = SharePercentages.hundredths(big(1, 1, 1));
    assertThat(out).containsExactly(3334, 3333, 3333);
    assertThat(out[0] + out[1] + out[2]).isEqualTo(SharePercentages.WHOLE);
  }

  @Test
  void exactSharesStayExact() {
    assertThat(
            SharePercentages.hundredths(
                big(450_000, 200_000, 120_000, 80_000, 60_000, 40_000, 30_000, 20_000)))
        .containsExactly(4500, 2000, 1200, 800, 600, 400, 300, 200);
  }

  @Test
  void zeroTotalAndEmptyYieldZeros() {
    assertThat(SharePercentages.hundredths(List.of())).isEmpty();
    assertThat(SharePercentages.hundredths(big(0, 0))).containsExactly(0, 0);
  }

  @Test
  void survivesAmountsBeyondLongRange() {
    BigInteger huge = BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(4));
    int[] out = SharePercentages.hundredths(List.of(huge, huge, BigInteger.ONE));
    assertThat(out[0] + out[1] + out[2]).isEqualTo(SharePercentages.WHOLE);
    assertThat(out[0]).isEqualTo(5000);
    assertThat(out[2]).isZero();
  }

  @Test
  void formatsUpToTwoDecimalsAndTinyShares() {
    assertThat(SharePercentages.format(4500, true)).isEqualTo("45%");
    assertThat(SharePercentages.format(1234, true)).isEqualTo("12.34%");
    assertThat(SharePercentages.format(1250, true)).isEqualTo("12.5%");
    assertThat(SharePercentages.format(5, true)).isEqualTo("0.05%");
    assertThat(SharePercentages.format(1, true)).isEqualTo("0.01%");
    assertThat(SharePercentages.format(10000, true)).isEqualTo("100%");
    assertThat(SharePercentages.format(0, true)).isEqualTo("<0.01%");
    assertThat(SharePercentages.format(0, false)).isEqualTo("0%");
  }

  private static List<BigInteger> big(long... values) {
    return java.util.Arrays.stream(values).mapToObj(BigInteger::valueOf).toList();
  }
}
