package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.model.InvalidIdempotencyKeyException;
import org.junit.jupiter.api.Test;

class ScopedIdempotencyTest {
  @Test
  void scopesTrustedOriginWithValidKey() {
    assertThat(ScopedIdempotency.key("rgm", "job-attempt-1")).isNotBlank();
  }

  @Test
  void rejectsBlankOrOverlongKeys() {
    assertThatThrownBy(() -> ScopedIdempotency.key("rgm", ""))
        .isInstanceOf(InvalidIdempotencyKeyException.class);
    assertThatThrownBy(() -> ScopedIdempotency.key("rgm", "x".repeat(129)))
        .isInstanceOf(InvalidIdempotencyKeyException.class);
  }
}
