package com.kholodilin.repogrowth.collection.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class GitHubBudgetPropertiesTest {
  @Test
  void defaultsAndValidation() {
    var props = props(0, 0, 0, 0, null, null);
    assertThat(props.coreHourly()).isEqualTo(3000);
    assertThat(props.searchPerMinute()).isEqualTo(20);
    assertThat(props.coreReserve()).isEqualTo(10);
    assertThat(props.searchReserve()).isEqualTo(1);
    assertThat(props.permitLease()).isEqualTo(Duration.ofSeconds(60));
    assertThat(props.allowedPublicIdentities()).isEmpty();
    assertThat(props.graphqlHourly()).isEqualTo(5000);
    assertThat(props.anonymousHourly()).isEqualTo(60);
    assertThat(props.graphqlPointCost()).isEqualTo(1);
    assertThat(props.toSettings().coreHourly()).isEqualTo(3000);

    assertThat(props(100, 50, 5, 1, Duration.ofSeconds(15), List.of()).permitLease())
        .isEqualTo(Duration.ofSeconds(15));
    assertThat(props(100, 50, 5, 1, Duration.ofMinutes(2), List.of()).permitLease())
        .isEqualTo(Duration.ofMinutes(2));
  }

  @Test
  void copiesAllowlist() {
    var props = props(100, 50, 5, 1, Duration.ofSeconds(60), List.of("github:user:1"));
    assertThat(props.allowedPublicIdentities()).containsExactly("github:user:1");
    assertThat(props.toSettings().allowsPublicIdentity("github:user:1")).isTrue();
  }

  @Test
  void rejectsInvalidPolicy() {
    assertThatThrownBy(() -> props(5, 20, 10, 1, Duration.ofSeconds(60), List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> props(100, 5, 10, 10, Duration.ofSeconds(60), List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> props(100, 50, -1, 1, Duration.ofSeconds(60), List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> props(100, 50, 5, -1, Duration.ofSeconds(60), List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> props(100, 50, 5, 1, Duration.ofSeconds(14), List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> props(100, 50, 5, 1, Duration.ofMinutes(2).plusSeconds(1), List.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static GitHubBudgetProperties props(
      long coreHourly,
      long searchPerMinute,
      long coreReserve,
      long searchReserve,
      Duration permitLease,
      List<String> allowedPublicIdentities) {
    return new GitHubBudgetProperties(
        coreHourly,
        searchPerMinute,
        coreReserve,
        searchReserve,
        permitLease,
        allowedPublicIdentities,
        0,
        0,
        0);
  }
}
