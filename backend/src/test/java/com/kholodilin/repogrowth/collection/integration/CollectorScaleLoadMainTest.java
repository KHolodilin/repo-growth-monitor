package com.kholodilin.repogrowth.collection.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CollectorScaleLoadMainTest {
  @ParameterizedTest
  @CsvSource({
    "LT-01,1000,1",
    "LT-02,1,1000",
    "LT-03,1000,10",
    "LT-04,100,20",
    "LT-05,50,20",
    "LT-06,200,5",
    "LT-07,100,5"
  })
  void profilesMatchStageASizing(String profile, int clients, int repos) {
    CollectorScaleLoadMain.ProfileSpec spec = CollectorScaleLoadMain.ProfileSpec.of(profile);
    assertThat(spec.clients()).isEqualTo(clients);
    assertThat(spec.reposPerClient()).isEqualTo(repos);
  }

  @Test
  void unknownProfileFails() {
    assertThatThrownBy(() -> CollectorScaleLoadMain.ProfileSpec.of("LT-99"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void requiresStandAndProfile() {
    assertThatThrownBy(() -> CollectorScaleLoadMain.run(new String[] {"--profile", "LT-01"}))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("--stand");
  }

  @Test
  void healthOnlyWithoutCollectCredentialsFailsSlo() throws Exception {
    // Negative tool check (TZ §13.4): unreachable stand / no Collect → non-zero exit, sloPass
    // false.
    int code =
        CollectorScaleLoadMain.run(
            new String[] {"--profile", "LT-01", "--stand", "http://127.0.0.1:9", "--minutes", "0"});
    assertThat(code).isNotZero();
  }

  @Test
  void emptyDispatchApplyOrRecoveryCannotPass() {
    List<Long> fast = List.of(20L);
    assertThat(
            CollectorScaleLoadMain.evaluateSlo(
                "LT-01", true, 1, 0, fast, List.of(), fast, List.of()))
        .isFalse();
    assertThat(
            CollectorScaleLoadMain.evaluateSlo(
                "LT-01", true, 1, 0, fast, fast, List.of(), List.of()))
        .isFalse();
    assertThat(CollectorScaleLoadMain.evaluateSlo("LT-06", true, 1, 0, fast, fast, fast, List.of()))
        .isFalse();
    assertThat(CollectorScaleLoadMain.evaluateSlo("LT-01", false, 1, 0, fast, fast, fast, fast))
        .isFalse();
    assertThat(CollectorScaleLoadMain.evaluateSlo("LT-06", true, 1, 0, fast, fast, fast, fast))
        .isTrue();
  }
}
