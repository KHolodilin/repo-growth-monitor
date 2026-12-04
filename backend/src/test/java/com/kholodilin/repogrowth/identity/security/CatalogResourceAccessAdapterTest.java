package com.kholodilin.repogrowth.identity.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import com.kholodilin.repogrowth.catalog.service.PublicationAccess;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CatalogResourceAccessAdapterTest {
  private ResourceAccessPolicy access;
  private CurrentUserAccess currentUser;
  private OwnerAccessPolicy ownerAccess;
  private CatalogResourceAccessAdapter adapter;

  @BeforeEach
  void setUp() {
    access = mock(ResourceAccessPolicy.class);
    currentUser = mock(CurrentUserAccess.class);
    ownerAccess = mock(OwnerAccessPolicy.class);
    adapter = new CatalogResourceAccessAdapter(access, currentUser, ownerAccess);
  }

  @Test
  void requireReadableMapsCatalogModuleOntoPublicationModule() {
    adapter.requireReadable(13L, PublicationAccess.Module.TRAFFIC);
    verify(access).requireReadable(13L, PublicationService.Module.TRAFFIC);
  }

  @Test
  void filterReadableDelegatesWithMappedModule() {
    when(access.filterReadable(List.of(1L, 2L), PublicationService.Module.DASHBOARD))
        .thenReturn(List.of(2L));

    assertThat(adapter.filterReadable(List.of(1L, 2L), PublicationAccess.Module.DASHBOARD))
        .containsExactly(2L);
  }

  @Test
  void canSeePrivateRepositoriesDelegatesToCurrentUser() {
    when(currentUser.canSeePrivateRepositories()).thenReturn(true);
    assertThat(adapter.canSeePrivateRepositories()).isTrue();
  }

  @Test
  void collectionStatusUsesOwnerAccessInsteadOfGlobalVisibility() {
    when(currentUser.canSeePrivateRepositories()).thenReturn(true);
    when(ownerAccess.isAdmin(null, 13L)).thenReturn(true);
    assertThat(adapter.canSeePrivateRepositories()).isTrue();
    assertThat(adapter.canSeeCollectionStatus(13L)).isTrue();
    assertThat(adapter.canSeeCollectionStatus(14L)).isFalse();
  }
}
