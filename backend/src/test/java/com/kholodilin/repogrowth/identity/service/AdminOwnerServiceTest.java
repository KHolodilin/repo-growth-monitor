package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.service.TrackedOwnerLookup;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AdminOwnerServiceTest {

  @Test
  void prefersConfiguredMockAdminOwner() {
    TrackedOwnerLookup trackedOwners = mock(TrackedOwnerLookup.class);
    AdminOwnerService service = new AdminOwnerService(trackedOwners, "northstar");
    assertThat(service.ownerLogin()).contains("northstar");
    assertThat(service.adminRepositoriesPath()).isEqualTo("/admin/owners/northstar/repositories");
    verifyNoInteractions(trackedOwners);
  }

  @Test
  void fallsBackToMostTrackedOwnerFromCatalog() {
    TrackedOwnerLookup trackedOwners = mock(TrackedOwnerLookup.class);
    when(trackedOwners.mostTrackedOwnerLogin()).thenReturn(Optional.of("KHolodilin"));
    AdminOwnerService service = new AdminOwnerService(trackedOwners, " ");
    assertThat(service.ownerLogin()).contains("KHolodilin");
    assertThat(service.adminRepositoriesPath()).isEqualTo("/admin/owners/KHolodilin/repositories");
  }

  @Test
  void emptyInstallLeavesOwnerUnknown() {
    TrackedOwnerLookup trackedOwners = mock(TrackedOwnerLookup.class);
    when(trackedOwners.mostTrackedOwnerLogin()).thenReturn(Optional.empty());
    AdminOwnerService service = new AdminOwnerService(trackedOwners, "");
    assertThat(service.ownerLogin()).isEmpty();
    assertThat(service.adminRepositoriesPath()).isEqualTo("/admin/repositories");
  }
}
