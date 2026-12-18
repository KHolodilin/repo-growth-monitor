package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.util.QuotaIdentityPolicy.PrincipalKind;
import org.junit.jupiter.api.Test;

/** U10 — principal grouping for shared budgets. */
class QuotaIdentityPolicyTest {

  @Test
  void userAndBotShareGithubUserKey() {
    assertThat(QuotaIdentityPolicy.forUser(42)).isEqualTo("github:user:42");
    assertThat(QuotaIdentityPolicy.forBot(42)).isEqualTo("github:user:42");
    assertThat(QuotaIdentityPolicy.kindOf("github:user:42")).isEqualTo(PrincipalKind.USER);
  }

  @Test
  void installationAndAnonymousAreDistinct() {
    assertThat(QuotaIdentityPolicy.forInstallation(99)).isEqualTo("github:installation:99");
    assertThat(QuotaIdentityPolicy.forAnonymousEgress("nat-east"))
        .isEqualTo("github:anonymous:nat-east");
    assertThat(QuotaIdentityPolicy.kindOf("github:installation:99"))
        .isEqualTo(PrincipalKind.INSTALLATION);
    assertThat(QuotaIdentityPolicy.kindOf("github:anonymous:nat-east"))
        .isEqualTo(PrincipalKind.ANONYMOUS);
  }

  @Test
  void unclassifiedDoesNotAllowIndependentBudget() {
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget(QuotaIdentityPolicy.UNCLASSIFIED))
        .isFalse();
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget(null)).isFalse();
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget("github:user:1")).isTrue();
  }

  @Test
  void sharedClassificationIsSystemSharedAndBudgetEligible() {
    assertThat(QuotaIdentityPolicy.SHARED_CLASSIFICATION).isEqualTo("github:shared:classification");
    assertThat(
            QuotaIdentityPolicy.isSystemSharedIdentity(QuotaIdentityPolicy.SHARED_CLASSIFICATION))
        .isTrue();
    assertThat(QuotaIdentityPolicy.isSystemSharedIdentity(QuotaIdentityPolicy.UNCLASSIFIED))
        .isFalse();
    assertThat(
            QuotaIdentityPolicy.allowsIndependentBudget(QuotaIdentityPolicy.SHARED_CLASSIFICATION))
        .isTrue();
  }

  @Test
  void rejectsNonPositiveAndBadAnonymous() {
    assertThatThrownBy(() -> QuotaIdentityPolicy.forUser(0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> QuotaIdentityPolicy.forAnonymousEgress(" "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> QuotaIdentityPolicy.forAnonymousEgress("bad space"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void differentHostsRemainCallerResponsibility() {
    // Keys themselves do not embed host; callers must not mix hosts under one key.
    assertThat(QuotaIdentityPolicy.forUser(7)).doesNotContain("api.github.com");
  }

  @Test
  void kindOfUnknownForms() {
    assertThat(QuotaIdentityPolicy.kindOf("github:main")).isEqualTo(PrincipalKind.UNKNOWN);
    assertThat(QuotaIdentityPolicy.kindOf("")).isEqualTo(PrincipalKind.UNKNOWN);
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget("github:main")).isTrue();
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget("github:credential:pat-a")).isFalse();
    assertThat(QuotaIdentityPolicy.allowsIndependentBudget("  ")).isFalse();
  }
}
