package com.kholodilin.collector.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PublicAccessSettingsTest {
  @Test
  void disabledDefaults() {
    PublicAccessSettings s = PublicAccessSettings.disabled();
    assertThat(s.enabled()).isFalse();
    assertThat(s.botConfigured()).isFalse();
    assertThat(s.anonymousConfigured()).isFalse();
  }

  @Test
  void botRequiresQuotaIdentity() {
    assertThatThrownBy(() -> new PublicAccessSettings(true, "tok", null, false, "default"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void blankTokenIsNotConfigured() {
    PublicAccessSettings s = new PublicAccessSettings(true, "  ", "github:user:1", true, " east ");
    assertThat(s.botConfigured()).isFalse();
    assertThat(s.anonymousConfigured()).isTrue();
    assertThat(s.anonymousEgressGroup()).isEqualTo("east");
  }

  @Test
  void blankEgressGroupDefaults() {
    PublicAccessSettings s = new PublicAccessSettings(false, null, null, false, "  ");
    assertThat(s.anonymousEgressGroup()).isEqualTo("default");
  }

  @Test
  void requireBotFieldsWhenConfigured() {
    PublicAccessSettings s =
        new PublicAccessSettings(true, "tok", "github:user:7", false, null);
    assertThat(s.requireBotToken()).isEqualTo("tok");
    assertThat(s.requireBotQuotaIdentity()).isEqualTo("github:user:7");
    assertThat(s.anonymousEgressGroup()).isEqualTo("default");
  }
}
