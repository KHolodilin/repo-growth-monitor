package com.kholodilin.collector.integration.credentials;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class QuotaBucketRegistryTest {
  @Test
  void putAndFindRoundTrip() {
    QuotaBucketRegistry registry = new QuotaBucketRegistry();
    assertThat(registry.find("owner-1", "3")).isEmpty();
    registry.put("owner-1", "3", "github:user:9");
    assertThat(registry.find("owner-1", "3")).contains("github:user:9");
    assertThat(registry.find("owner-1", "4")).isEmpty();
  }

  @Test
  void rejectsBlankIdentity() {
    QuotaBucketRegistry registry = new QuotaBucketRegistry();
    assertThatThrownBy(() -> registry.put("owner-1", "1", " "))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
