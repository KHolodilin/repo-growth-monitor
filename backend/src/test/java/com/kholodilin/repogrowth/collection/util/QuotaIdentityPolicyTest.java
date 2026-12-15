package com.kholodilin.repogrowth.collection.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** U10 (backend) — refuse independent budgets for unclassified principals. */
class QuotaIdentityPolicyTest {

  @Test
  void classifiedKeysAllowIndependentBudget() {
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget(QuotaIdentityPolicy.forUser(1)))
        .isTrue();
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget(QuotaIdentityPolicy.forInstallation(2)))
        .isTrue();
    assertThat(
            QuotaIdentityPolicy.allowsIndependentBudget(
                QuotaIdentityPolicy.forAnonymousEgress("edge-1")))
        .isTrue();
  }

  @Test
  void unclassifiedRejected() {
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget(QuotaIdentityPolicy.UNCLASSIFIED))
        .isFalse();
    assertThatThrownBy(() -> QuotaIdentityPolicy.forUser(-1))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
