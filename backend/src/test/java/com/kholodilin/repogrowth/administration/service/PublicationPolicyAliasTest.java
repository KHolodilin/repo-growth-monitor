package com.kholodilin.repogrowth.administration.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.administration.model.PublicPathResolution;
import com.kholodilin.repogrowth.administration.model.PublicationModule;
import com.kholodilin.repogrowth.administration.model.PublicationPolicy;
import org.junit.jupiter.api.Test;

class PublicationPolicyAliasTest {

  @Test
  void nestedAliasesRoundTripToModelTypes() {
    PublicationService.Policy policy =
        new PublicationService.Policy(true, false, true, false, true, false);
    PublicationPolicy model = policy.toModel();
    assertThat(model.dashboard()).isTrue();
    assertThat(PublicationService.Policy.from(model)).isEqualTo(policy);

    PublicPathResolution resolution = new PublicPathResolution(1L, 2L, "/acme/demo", true);
    assertThat(PublicationService.Resolved.from(resolution))
        .isEqualTo(new PublicationService.Resolved(1L, 2L, "/acme/demo", true));

    for (PublicationService.Module module : PublicationService.Module.values()) {
      assertThat(module.toModel()).isEqualTo(PublicationModule.valueOf(module.name()));
    }
  }
}
