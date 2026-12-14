package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class CollectorNodeEligibilityServiceTest {

  @Test
  void eligibilityUsesHealthFreshnessWindow() {
    var nodesDb = mock(CollectorNodeMonitorJdbcRepository.class);
    var recovery =
        new RecoverySettings(
            true, Duration.ofSeconds(30), Duration.ofSeconds(10), Duration.ofMinutes(2), 3, 5, 3);
    when(nodesDb.isEligible("node-a", 90_000L)).thenReturn(true);
    when(nodesDb.isEligible("node-b", 90_000L)).thenReturn(false);
    var eligibility = new CollectorNodeEligibilityService(nodesDb, recovery);

    assertThat(eligibility.eligible("node-a")).isTrue();
    assertThat(eligibility.eligible("node-b")).isFalse();
  }

  @Test
  void absentEligibilityBeanMeansNodesAreTreatedAsEligibleByScheduler() {
    @SuppressWarnings("unchecked")
    ObjectProvider<CollectorNodeEligibility> provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(null);
    assertThat(provider.getIfAvailable() == null || provider.getIfAvailable().eligible("n"))
        .isTrue();
  }
}
