package com.kholodilin.repogrowth.common.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DemoUiIdsTest {

  @Test
  void directoryLoginsAndCanonicalOwners() {
    assertThat(DemoUiIds.OWNER_LOGIN).isEqualTo("northstar");
    assertThat(DemoUiIds.ORBIT_OWNER_LOGIN).isEqualTo("orbit");
    assertThat(DemoUiIds.QUASAR_OWNER_LOGIN).isEqualTo("quasar");
    assertThat(DemoUiIds.directoryOwnerLogin(0)).isEqualTo("atlas-01");
    assertThat(DemoUiIds.directoryOwnerLogin(29)).isEqualTo("atlas-30");
    assertThat(DemoUiIds.UI_REPOSITORY_COUNT).isEqualTo(71);
    assertThat(DemoUiIds.LONG_LOGIN_OWNER).hasSize(39);
  }
}
