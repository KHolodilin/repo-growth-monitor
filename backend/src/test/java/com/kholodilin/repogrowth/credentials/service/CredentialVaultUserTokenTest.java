package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.CredentialLockHandle;
import com.kholodilin.repogrowth.credentials.model.CredentialVaultSettings;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import com.kholodilin.repogrowth.credentials.model.LockedCredentialRow;
import com.kholodilin.repogrowth.credentials.model.UserCredentialMetadata;
import com.kholodilin.repogrowth.credentials.repository.CredentialJdbcRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class CredentialVaultUserTokenTest {

  CredentialJdbcRepository credentials;
  CollectionWorkCanceller collectionWork;
  CredentialVault vault;
  Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);

  @BeforeEach
  void setUp() {
    credentials = mock(CredentialJdbcRepository.class);
    collectionWork = mock(CollectionWorkCanceller.class);
    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(inv ->
            inv.getArgument(0, org.springframework.transaction.support.TransactionCallback.class)
                .doInTransaction(new SimpleTransactionStatus()));
    lenient()
        .doAnswer(inv -> {
          inv.getArgument(0, java.util.function.Consumer.class)
              .accept(new SimpleTransactionStatus());
          return null;
        })
        .when(tx)
        .executeWithoutResult(any());
    byte[] key = new byte[32];
    for (int i = 0; i < key.length; i++) {
      key[i] = (byte) i;
    }
    String encoded = Base64.getEncoder().encodeToString(key);
    CredentialVaultSettings settings =
        new CredentialVaultSettings(true, "k1", Map.of("k1", encoded), Duration.ofMinutes(5));
    CredentialEncryption encryption = new CredentialEncryption(settings);
    vault = new CredentialVault(credentials, tx, encryption, settings, clock, collectionWork);
  }

  @Test
  void putUserTokenValidatesAndStores() {
    assertThatThrownBy(() -> vault.putUserToken(9L, " ", null, "ghp_x", null, 9L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Token name");
    assertThatThrownBy(() -> vault.putUserToken(9L, "ok", null, "bad token", null, 9L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid credential");
    assertThatThrownBy(() ->
            vault.putUserToken(9L, "ok", null, "ghp_ok", Instant.parse("2020-01-01T00:00:00Z"), 9L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("future");

    when(credentials.lockActiveUserCredential(9L)).thenReturn(Optional.empty());
    when(credentials.lockCredentialByRef("user-9"))
        .thenReturn(new CredentialLockHandle(100L, 0L, null));
    when(credentials.activeUserCredential(9L)).thenReturn(Optional.of(activeRow(1L)));

    UserCredentialMetadata stored =
        vault.putUserToken(9L, "Newcomer · personal", "  ", "ghp_secret_token", null, 9L);
    assertThat(stored.ref()).isEqualTo("user-9");
    assertThat(stored.version()).isEqualTo(1L);
    verify(credentials).ensureCredentialRow("user-9");
    verify(credentials)
        .insertCredentialVersion(eq(100L), eq(1L), any(EncryptedCredential.class), isNull());
    verify(credentials)
        .updateUserMetadata(eq(100L), eq(9L), eq("Newcomer · personal"), isNull(), eq(9L));
  }

  @Test
  void replaceAndRevokeUserToken() {
    assertThatThrownBy(() -> vault.replaceUserToken(9L, " ", null, 1L))
        .isInstanceOf(ApiException.class);

    LockedCredentialRow existing = lockedUser(1L);
    when(credentials.lockActiveUserCredential(9L)).thenReturn(Optional.of(existing));
    when(credentials.activeUserCredential(9L)).thenReturn(Optional.of(activeRow(2L)));

    UserCredentialMetadata replaced = vault.replaceUserToken(9L, "ghp_replacement", null, 1L);
    assertThat(replaced.version()).isEqualTo(2L);
    verify(credentials)
        .insertCredentialVersion(eq(100L), eq(2L), any(EncryptedCredential.class), isNull());

    when(credentials.lockActiveUserCredential(9L)).thenReturn(Optional.of(existing));
    assertThat(vault.revokeUserToken(9L)).isTrue();
    verify(collectionWork).cancelForCredentialRef("user-9");
    verify(credentials).revokeByRef("user-9");

    when(credentials.lockActiveUserCredential(9L)).thenReturn(Optional.empty());
    when(credentials.activeUserCredential(9L)).thenReturn(Optional.empty());
    assertThat(vault.revokeUserToken(9L)).isFalse();
    assertThat(vault.findActiveUserCredential(9L)).isEmpty();
    when(credentials.userIdForCredentialRef("user-9")).thenReturn(Optional.of(9L));
    assertThat(vault.userIdForCredentialRef("user-9")).contains(9L);
  }

  @Test
  void revokeUserTokenRollsBackWhenCollectionCancelFails() {
    LockedCredentialRow existing = lockedUser(1L);
    when(credentials.lockActiveUserCredential(9L)).thenReturn(Optional.of(existing));
    doThrow(new IllegalStateException("cancel failed"))
        .when(collectionWork)
        .cancelForCredentialRef("user-9");

    assertThatThrownBy(() -> vault.revokeUserToken(9L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("cancel failed");
    verify(credentials, never()).revokeByRef("user-9");
  }

  @Test
  void putUserTokenConflictsAndRejectsLongDescription() {
    assertThatThrownBy(
            () -> vault.putUserToken(9L, "ok", "x".repeat(4001), "ghp_ok_token", null, 9L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Description");

    when(credentials.lockActiveUserCredential(9L)).thenReturn(Optional.of(lockedUser(1L)));
    assertThatThrownBy(() -> vault.putUserToken(9L, "ok", "d", "ghp_ok_token", null, 9L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("already has an active credential");
  }

  @Test
  void replaceUserTokenVersionConflictAndExpiryMapping() {
    when(credentials.lockActiveUserCredential(9L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> vault.replaceUserToken(9L, "ghp_ok_token", null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Active credential");

    LockedCredentialRow existing = lockedUser(3L);
    when(credentials.lockActiveUserCredential(9L)).thenReturn(Optional.of(existing));
    assertThatThrownBy(() -> vault.replaceUserToken(9L, "ghp_ok_token", null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("version conflict");

    UserCredentialMetadata typed = activeRow(1L);
    when(credentials.activeUserCredential(9L)).thenReturn(Optional.of(typed));
    assertThat(vault.findActiveUserCredential(9L)).containsSame(typed);
  }

  private static LockedCredentialRow lockedUser(long version) {
    return new LockedCredentialRow(
        100L, "user-9", null, 9L, "Newcomer · personal", null, version, false, 9L, null);
  }

  private static UserCredentialMetadata activeRow(long version) {
    return new UserCredentialMetadata(
        "user-9", 9L, "Newcomer · personal", null, version, false, null, 9L);
  }
}
