package com.kholodilin.repogrowth.collection.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PreviouslyInTopPolicyTest {

  @Test
  void firstCollectDoesNotConfirm() {
    assertThat(PreviouslyInTopPolicy.freeze(false, null, 50)).isFalse();
  }

  @Test
  void knownAbsenceDoesNotConfirm() {
    assertThat(PreviouslyInTopPolicy.freeze(true, null, 50)).isFalse();
  }

  @Test
  void positionOutsideLimitDoesNotConfirm() {
    assertThat(PreviouslyInTopPolicy.freeze(true, 51, 50)).isFalse();
  }

  @Test
  void positionInsideLimitRequiresConfirm() {
    assertThat(PreviouslyInTopPolicy.freeze(true, 1, 50)).isTrue();
    assertThat(PreviouslyInTopPolicy.freeze(true, 50, 50)).isTrue();
  }
}
