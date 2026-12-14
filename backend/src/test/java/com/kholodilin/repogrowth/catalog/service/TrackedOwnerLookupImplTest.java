package com.kholodilin.repogrowth.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.catalog.repository.GitHubOwnerJdbcRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TrackedOwnerLookupImplTest {

  @Test
  void delegatesToOwnerRepository() {
    GitHubOwnerJdbcRepository owners = mock(GitHubOwnerJdbcRepository.class);
    when(owners.findMostTrackedOwnerLogin())
        .thenReturn(Optional.of("KHolodilin"), Optional.empty());
    TrackedOwnerLookupImpl lookup = new TrackedOwnerLookupImpl(owners);

    assertThat(lookup.mostTrackedOwnerLogin()).contains("KHolodilin");
    assertThat(lookup.mostTrackedOwnerLogin()).isEmpty();
  }
}
