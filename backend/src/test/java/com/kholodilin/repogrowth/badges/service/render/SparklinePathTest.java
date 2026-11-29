package com.kholodilin.repogrowth.badges.service.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.badges.model.render.ChartPoint;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class SparklinePathTest {
  @Test
  void buildsDeterministicExactGeometry() {
    assertThat(SparklinePath.path(null, 100, 20)).isEmpty();
    assertThat(SparklinePath.path(List.of(), 100, 20)).isEmpty();

    assertThat(SparklinePath.path(List.of(point(1, 5)), 100, 20))
        .isEqualTo("M0,10.00 L100.00,10.00");

    // Rising series: first point near bottom clamp, last near top clamp.
    assertThat(SparklinePath.path(List.of(point(1, 0), point(2, 10)), 100, 20))
        .isEqualTo("M0.00,19.50 L100.00,0.50");

    // Flat series uses range floor of 1.0 so y stays at bottom clamp.
    assertThat(SparklinePath.path(List.of(point(1, 5), point(2, 5)), 100, 20))
        .isEqualTo("M0.00,19.50 L100.00,19.50");

    String three = SparklinePath.path(List.of(point(1, 1), point(2, 5), point(3, 3)), 100, 20);
    // x at 0, 50, 100; y uses min=1 max=5 range=4
    // y for value 3: 20 - ((3-1)/4)*20 = 10.00
    assertThat(three).isEqualTo("M0.00,19.50 L50.00,0.50 L100.00,10.00");
    assertThat(SparklinePath.path(List.of(point(1, 1), point(2, 5), point(3, 3)), 100, 20))
        .isEqualTo(three);
  }

  private static ChartPoint point(int day, long value) {
    return new ChartPoint(LocalDate.of(2024, 1, day), value);
  }
}
