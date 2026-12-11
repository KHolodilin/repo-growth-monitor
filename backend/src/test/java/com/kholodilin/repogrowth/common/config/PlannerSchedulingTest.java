package com.kholodilin.repogrowth.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link PlannerScheduling} is gated by both {@code spring.task.scheduling.enabled} and {@code
 * rgm.planner.enabled} ({@code matchIfMissing=true}). Reflection / {@code != null} smokes do not
 * cover those conditions.
 */
class PlannerSchedulingTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(PlannerScheduling.class);

  @Test
  void presentWhenBothFlagsMissing() {
    runner.run(context -> {
      assertThat(context).hasNotFailed();
      assertThat(context).hasSingleBean(PlannerScheduling.class);
    });
  }

  @Test
  void presentWhenBothFlagsTrue() {
    runner
        .withPropertyValues("spring.task.scheduling.enabled=true", "rgm.planner.enabled=true")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).hasSingleBean(PlannerScheduling.class);
        });
  }

  @Test
  void absentWhenSpringTaskSchedulingDisabled() {
    runner
        .withPropertyValues("spring.task.scheduling.enabled=false")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).doesNotHaveBean(PlannerScheduling.class);
        });
  }

  @Test
  void absentWhenPlannerDisabled() {
    runner
        .withPropertyValues("rgm.planner.enabled=false")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).doesNotHaveBean(PlannerScheduling.class);
        });
  }

  @Test
  void absentWhenEitherFlagFalse() {
    runner
        .withPropertyValues("spring.task.scheduling.enabled=true", "rgm.planner.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(PlannerScheduling.class));
    runner
        .withPropertyValues("spring.task.scheduling.enabled=false", "rgm.planner.enabled=true")
        .run(context -> assertThat(context).doesNotHaveBean(PlannerScheduling.class));
  }
}
