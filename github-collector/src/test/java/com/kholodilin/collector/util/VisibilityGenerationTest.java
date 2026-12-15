package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** U08–U09 — rights version and public→private generation isolation. */
class VisibilityGenerationTest {

  @Test
  void differentRightsVersionsDoNotSharePrivateCache() {
    var a = VisibilityGeneration.privateScope("api.github.com", "1", "client-a", "v1", 1);
    var b = VisibilityGeneration.privateScope("api.github.com", "1", "client-a", "v2", 1);
    assertThat(VisibilityGeneration.canPublish(a, b)).isFalse();
  }

  @Test
  void sameClientRightsAndGenerationCanPublish() {
    var scope = VisibilityGeneration.privateScope("api.github.com", "9", "c1", "rv-3", 4);
    assertThat(VisibilityGeneration.canPublish(scope, scope)).isTrue();
  }

  @Test
  void publicToPrivateInvalidatesPublicPayload() {
    var pub = VisibilityGeneration.publicScope("api.github.com", "55", "rv-1", 2);
    var priv = VisibilityGeneration.privateScope("api.github.com", "55", "c1", "rv-1", 3);
    assertThat(VisibilityGeneration.publicPayloadStillValid(pub, priv)).isFalse();
  }

  @Test
  void latePublicGenerationMismatchBlocksPublish() {
    var stored = VisibilityGeneration.publicScope("api.github.com", "2", "rv", 1);
    var current = VisibilityGeneration.publicScope("api.github.com", "2", "rv", 2);
    assertThat(VisibilityGeneration.canPublish(stored, current)).isFalse();
    assertThat(VisibilityGeneration.publicPayloadStillValid(stored, current)).isFalse();
  }

  @Test
  void distinctClientsKeepPrivateScopesSeparate() {
    var a = VisibilityGeneration.privateScope("h", "1", "A", "rv", 1);
    var b = VisibilityGeneration.privateScope("h", "1", "B", "rv", 1);
    assertThat(a.accessScope()).isNotEqualTo(b.accessScope());
    assertThat(VisibilityGeneration.canPublish(a, b)).isFalse();
  }
}
