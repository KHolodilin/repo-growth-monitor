package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.util.AccessSourcePolicy.SourceKind;
import com.kholodilin.collector.util.AccessSourcePolicy.Visibility;
import org.junit.jupiter.api.Test;

/** U07 — traffic/discovery never use public replacement. */
class AccessSourcePolicyTest {
  @Test
  void trafficAlwaysAssignedClient() {
    assertThat(
            AccessSourcePolicy.resolve(TaskType.TRAFFIC, Visibility.PUBLIC, true))
        .isEqualTo(SourceKind.ASSIGNED_CLIENT);
    assertThat(
            AccessSourcePolicy.resolve(TaskType.REFERRERS, Visibility.PUBLIC, true))
        .isEqualTo(SourceKind.ASSIGNED_CLIENT);
    assertThat(
            AccessSourcePolicy.resolve(
                TaskType.DISCOVER_REPOSITORIES, Visibility.PUBLIC, true))
        .isEqualTo(SourceKind.ASSIGNED_CLIENT);
    assertThat(
            AccessSourcePolicy.resolve(
                TaskType.CHECK_GITHUB_ACCESS, Visibility.UNKNOWN, true))
        .isEqualTo(SourceKind.ASSIGNED_CLIENT);
  }

  @Test
  void publicStatsMayUseBotWhenEnabled() {
    assertThat(AccessSourcePolicy.resolve(TaskType.STATS, Visibility.PUBLIC, true))
        .isEqualTo(SourceKind.PUBLIC_BOT);
    assertThat(AccessSourcePolicy.resolve(TaskType.STATS, Visibility.PRIVATE, true))
        .isEqualTo(SourceKind.ASSIGNED_CLIENT);
    assertThat(AccessSourcePolicy.resolve(TaskType.STATS, Visibility.PUBLIC, false))
        .isEqualTo(SourceKind.ASSIGNED_CLIENT);
  }

  @Test
  void anonymousOnlyForPublicStatsOrLanguages() {
    assertThat(AccessSourcePolicy.allowsAnonymous(TaskType.STATS, Visibility.PUBLIC)).isTrue();
    assertThat(AccessSourcePolicy.allowsAnonymous(TaskType.TRAFFIC, Visibility.PUBLIC)).isFalse();
    assertThat(AccessSourcePolicy.allowsAnonymous(TaskType.STATS, Visibility.PRIVATE)).isFalse();
  }
}
