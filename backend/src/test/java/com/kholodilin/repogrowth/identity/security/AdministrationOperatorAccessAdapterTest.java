package com.kholodilin.repogrowth.identity.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.service.PublicationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdministrationOperatorAccessAdapterTest {

  @Mock ResourceAccessPolicy access;
  @Mock CurrentUserAccess currentUser;
  @InjectMocks AdministrationOperatorAccessAdapter adapter;

  @Test
  void delegatesPrivateVisibilityToCurrentUser() {
    when(currentUser.canSeePrivateRepositories()).thenReturn(true);
    assertThat(adapter.canSeePrivateRepositories()).isTrue();
  }

  @Test
  void mutateGateUsesDashboardMutateAction() {
    adapter.requireMutate(13L);
    verify(access)
        .requireAction(
            13L, ResourceAccessPolicy.ResourceAction.MUTATE, PublicationService.Module.DASHBOARD);
  }

  @Test
  void userIdComesFromApplicationPrincipal() {
    assertThat(adapter.userId(new AppUserPrincipal(7L, "admin"))).isEqualTo(7L);
  }
}
