package com.kholodilin.collector.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class GitHubBudgetSettingsTest {
  @Test
  void defaultsGraphqlAndAnonymousCeilingsWhenZero() {
    GitHubBudgetSettings settings =
        new GitHubBudgetSettings(100, 20, 5, 1, Duration.ofSeconds(60), null, 0, 0, 0);

    assertThat(settings.graphqlHourly()).isEqualTo(5_000);
    assertThat(settings.anonymousHourly()).isEqualTo(60);
    assertThat(settings.graphqlPointCost()).isEqualTo(1);
    assertThat(settings.allowedPublicIdentities()).isEmpty();
  }

  @Test
  void allowsOnlyConfiguredPublicIdentities() {
    GitHubBudgetSettings settings =
        new GitHubBudgetSettings(
            100, 20, 5, 1, Duration.ofSeconds(60), List.of("github:public:1"), 500, 30, 2);

    assertThat(settings.allowsPublicIdentity("github:public:1")).isTrue();
    assertThat(settings.allowsPublicIdentity("github:public:2")).isFalse();
    assertThat(settings.allowsPublicIdentity(null)).isFalse();
  }
}
