package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.collection.configuration.CollectorHttpClientConfiguration;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeClient;
import com.kholodilin.repogrowth.collection.model.RecoverySettings;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * IT-01: recovery beans and {@code @Scheduled} tick wiring with scheduling on. AbstractPostgresTest
 * defaults scheduling off; this suite re-enables it with recovery.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.allow-http=true",
      "rgm.orchestration.recovery.enabled=true",
      "rgm.orchestration.recovery.node-interval=1s",
      "rgm.orchestration.recovery.stalled-after=5s",
      "rgm.orchestration.recovery.failure-threshold=2",
      "rgm.orchestration.recovery.minimum-age=0s",
      "rgm.orchestration.recovery.tick-interval=60000",
      "rgm.orchestration.nodes[0].key=node-a",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://node-a.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].service-token=service-test-secret-012345678901234567",
      "rgm.orchestration.nodes[0].resolve-token=resolve-test-secret-012345678901234567"
    })
class RecoverySchedulingIT extends AbstractPostgresTest {

  @DynamicPropertySource
  static void enableScheduling(DynamicPropertyRegistry registry) {
    registry.add("spring.task.scheduling.enabled", () -> "true");
  }

  @Autowired ApplicationContext context;
  @Autowired RecoverySettings recoverySettings;

  @Test
  void recoveryBeansExistWhenEnabledWithSchedulingOn() {
    assertThat(recoverySettings.enabled()).isTrue();
    assertThat(context.getBeanNamesForType(CollectorNodeMonitor.class)).isNotEmpty();
    assertThat(context.getBeanNamesForType(CollectorAttemptReconciler.class)).isNotEmpty();
    assertThat(context.getBeanNamesForType(CollectorNodeClient.class)).isNotEmpty();
    assertThat(context.getBeanNamesForType(CollectionHangRepairService.class)).isNotEmpty();
    assertThat(context.getBeanNamesForType(CollectorHttpClientConfiguration.class)).isNotEmpty();
  }

  @Test
  void recoveryTickRunsWithoutActiveTransaction() {
    CollectorNodeMonitor monitor = context.getBean(CollectorNodeMonitor.class);
    monitor.tick();
  }
}
