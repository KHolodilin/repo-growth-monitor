package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.collection.util.AdminCollectionJobMapping;
import org.junit.jupiter.api.Test;

class AdminCollectionJobMappingTest {
  @Test
  void mapsStatsAndTerminalStates() {
    assertThat(AdminCollectionJobMapping.jobType("STATS")).isEqualTo("REPOSITORY_STATS");
    assertThat(AdminCollectionJobMapping.jobType("TRAFFIC")).isEqualTo("TRAFFIC");
    assertThat(AdminCollectionJobMapping.status("SUCCEEDED")).isEqualTo("SUCCESS");
    assertThat(AdminCollectionJobMapping.status("READY")).isEqualTo("WAITING");
    assertThat(AdminCollectionJobMapping.status("ACCEPTED")).isEqualTo("PLANNED");
    assertThat(AdminCollectionJobMapping.status("FAILED")).isEqualTo("FAILED");
    assertThat(AdminCollectionJobMapping.succeeded("SUCCEEDED")).isTrue();
    assertThat(AdminCollectionJobMapping.succeeded("READY")).isFalse();
  }
}
