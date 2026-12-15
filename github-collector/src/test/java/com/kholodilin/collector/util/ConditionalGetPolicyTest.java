package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.util.ConditionalGetPolicy.Outcome;
import com.kholodilin.collector.util.ConditionalGetPolicy.Validators;
import org.junit.jupiter.api.Test;

/** U27 — ETag / 304 / missing body / per-page validators. */
class ConditionalGetPolicyTest {

  @Test
  void threeOhFourWithCachedBodyReuses() {
    assertThat(ConditionalGetPolicy.onResponse(304, true, new Validators("\"abc\"", null)))
        .isEqualTo(Outcome.REUSE_CACHED_BODY);
  }

  @Test
  void threeOhFourWithoutBodyForcesRefetch() {
    assertThat(ConditionalGetPolicy.onResponse(304, false, new Validators("\"abc\"", null)))
        .isEqualTo(Outcome.MUST_REFETCH);
  }

  @Test
  void successAppliesNewBody() {
    assertThat(ConditionalGetPolicy.onResponse(200, true, new Validators("\"n\"", "Mon, 1")))
        .isEqualTo(Outcome.APPLY_NEW_BODY);
  }

  @Test
  void pageKeysIsolateSecondPage() {
    assertThat(ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 1))
        .isEqualTo("/repos/o/r/contributors");
    assertThat(ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 2))
        .isEqualTo("/repos/o/r/contributors?page=2");
    assertThat(ConditionalGetPolicy.pageKey("/repos/o/r/contributors?per_page=100", 2))
        .isEqualTo("/repos/o/r/contributors?per_page=100&page=2");
  }

  @Test
  void emptyStoredValidatorsSkipConditionalHeaders() {
    assertThat(ConditionalGetPolicy.forRequest(new Validators(null, " "))).isEmpty();
    assertThat(ConditionalGetPolicy.forRequest(new Validators("\"e\"", null)))
        .contains(new Validators("\"e\"", null));
  }
}
