package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.credentials.repository.CredentialJdbcRepository;
import org.junit.jupiter.api.Test;

class CredentialPresenceTest {

  @Test
  void reportsWhetherAnActiveCredentialIsStored() {
    CredentialJdbcRepository repository = mock(CredentialJdbcRepository.class);
    CredentialPresence presence = new CredentialPresence(repository);

    when(repository.hasActiveCredential()).thenReturn(true, false);

    assertThat(presence.hasActiveCredential()).isTrue();
    assertThat(presence.hasActiveCredential()).isFalse();
  }
}
