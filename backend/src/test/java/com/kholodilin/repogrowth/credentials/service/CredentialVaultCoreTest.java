package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.credentials.model.CredentialLeaseRow;
import com.kholodilin.repogrowth.credentials.model.CredentialLockHandle;
import com.kholodilin.repogrowth.credentials.model.CredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.CredentialVaultSettings;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import com.kholodilin.repogrowth.credentials.model.LockedCredentialRow;
import com.kholodilin.repogrowth.credentials.model.OwnerCredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.RepositoryCredentialBinding;
import com.kholodilin.repogrowth.credentials.repository.CredentialStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class CredentialVaultCoreTest {

  CredentialStore credentials;
  CollectionWorkCanceller collectionWork;
  CredentialVault vault;
  CredentialEncryption encryption;
  Clock clock = Clock.fixed(Instant.parse("2026-12-03T12:00:00Z"), ZoneOffset.UTC);

  @BeforeEach
  void setUp() {
    credentials = mock(CredentialStore.class);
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
    encryption = new CredentialEncryption(settings);
    vault =
        new CredentialVaultService(credentials, tx, encryption, settings, clock, collectionWork);
  }

  @Test
  void rotateValidatesRefQuotaAndToken() {
    assertThatThrownBy(() -> vault.rotate("bad ref", "ghp_token", null))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> vault.rotate("ref", "ghp_token", null, "bad quota!"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("quota");
    assertThatThrownBy(() -> vault.rotate("ref", "bad token", null))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid credential");
  }

  @Test
  void rotateActivatesNewVersionAndPreservesQuotaIdentity() {
    CredentialLockHandle locked = lockHandle(10L, 2L, "quota-a");
    when(credentials.lockCredentialByRef("shared-ref")).thenReturn(locked);
    Instant expiry = Instant.parse("2027-06-01T00:00:00Z");
    CredentialVault.Metadata rotated =
        vault.rotate("shared-ref", "ghp_new_token", expiry, "quota-b");
    assertThat(rotated.ref()).isEqualTo("shared-ref");
    assertThat(rotated.version()).isEqualTo(3L);
    assertThat(rotated.quotaIdentity()).isEqualTo("quota-b");
    verify(credentials)
        .insertCredentialVersion(eq(10L), eq(3L), any(EncryptedCredential.class), eq(expiry));
    verify(credentials).updateQuotaIdentity(10L, "quota-b");

    when(credentials.lockCredentialByRef("shared-ref")).thenReturn(locked);
    CredentialVault.Metadata reusedQuota = vault.rotate("shared-ref", "ghp_other", null, null);
    assertThat(reusedQuota.quotaIdentity()).isEqualTo("quota-a");
  }

  @Test
  void metadataRecordMirrorsCredentialMetadata() {
    CredentialMetadata model =
        new CredentialMetadata("ref-1", 4L, true, Instant.parse("2027-01-01T00:00:00Z"), "q");
    CredentialVault.Metadata alias = CredentialVault.Metadata.from(model);
    assertThat(alias.ref()).isEqualTo("ref-1");
    assertThat(alias.version()).isEqualTo(4L);
    assertThat(alias.revoked()).isTrue();
    assertThat(alias.expiresAt()).isEqualTo(model.expiresAt());
    assertThat(alias.quotaIdentity()).isEqualTo("q");
  }

  @Test
  void bindRequiresRepositoryAndActiveCredential() {
    when(credentials.repositoryExistsForUpdate(42L)).thenReturn(false);
    assertThatThrownBy(() -> vault.bind(42L, "missing"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Repository");

    when(credentials.repositoryExistsForUpdate(42L)).thenReturn(true);
    when(credentials.activeCredentialIdByRef("missing")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> vault.bind(42L, "missing"))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Active credential");

    when(credentials.activeCredentialIdByRef("owner-7")).thenReturn(Optional.of(99L));
    when(credentials.activeRepositoryBinding(42L)).thenReturn(List.of());
    AuthorizationScope bound = vault.bind(42L, "owner-7");
    assertThat(bound.credentialRef()).isEqualTo("owner-7");
    verify(credentials).upsertRepositoryBinding(eq(42L), eq(99L), any(UUID.class));
    verify(collectionWork, never()).replaceStaleRepositoryWork(42L);
  }

  @Test
  void bindKeepsContextWhenTheCredentialRefIsUnchanged() {
    UUID context = UUID.fromString("11111111-1111-1111-1111-111111111111");
    when(credentials.repositoryExistsForUpdate(42L)).thenReturn(true);
    when(credentials.activeCredentialIdByRef("owner-7")).thenReturn(Optional.of(99L));
    when(credentials.activeRepositoryBinding(42L))
        .thenReturn(List.of(new RepositoryCredentialBinding(context, "owner-7")));

    AuthorizationScope kept = vault.bind(42L, "owner-7");

    assertThat(kept.context()).isEqualTo(context.toString());
    assertThat(kept.credentialRef()).isEqualTo("owner-7");
    verify(credentials, never()).upsertRepositoryBinding(eq(42L), eq(99L), any(UUID.class));
    verify(collectionWork, never()).replaceStaleRepositoryWork(42L);
  }

  @Test
  void bindRotatesContextAndRequeuesWhenTheCredentialRefChanges() {
    UUID previous = UUID.fromString("11111111-1111-1111-1111-111111111111");
    when(credentials.repositoryExistsForUpdate(42L)).thenReturn(true);
    when(credentials.activeCredentialIdByRef("owner-8")).thenReturn(Optional.of(100L));
    when(credentials.activeRepositoryBinding(42L))
        .thenReturn(List.of(new RepositoryCredentialBinding(previous, "owner-7")));

    AuthorizationScope rebound = vault.bind(42L, "owner-8");

    assertThat(rebound.credentialRef()).isEqualTo("owner-8");
    assertThat(rebound.context()).isNotEqualTo(previous.toString());
    verify(credentials).upsertRepositoryBinding(eq(42L), eq(100L), any(UUID.class));
    verify(collectionWork).replaceStaleRepositoryWork(42L);
  }

  @Test
  void ownerRefHelpersAndRevoke() {
    assertThat(CredentialVault.ownerRef(12L)).isEqualTo("owner-12");
    assertThat(CredentialVault.userRef(8L)).isEqualTo("user-8");
    when(credentials.revokeByRef("shared")).thenReturn(true);
    assertThat(vault.revoke("shared")).isTrue();
  }

  @Test
  void putOwnerTokenBindsRepositoriesAndRejectsDuplicates() {
    assertThatThrownBy(() -> vault.putOwnerToken(1L, " ", null, "ghp_ok", null, 1L))
        .isInstanceOf(ApiException.class);

    when(credentials.lockActiveOwnerCredential(1L)).thenReturn(Optional.of(ownerRow()));
    assertThatThrownBy(() -> vault.putOwnerToken(1L, "Owner", null, "ghp_ok", null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("already has an active credential");

    when(credentials.lockActiveOwnerCredential(1L)).thenReturn(Optional.empty());
    when(credentials.lockCredentialByRef("owner-1")).thenReturn(lockHandle(50L, 0L, null));
    when(credentials.activeOwnerCredential(1L)).thenReturn(Optional.of(ownerActive(1L, 1L)));
    when(credentials.repositoryIdsForOwner(1L)).thenReturn(List.of(10L, 11L));
    when(credentials.repositoryExistsForUpdate(10L)).thenReturn(true);
    when(credentials.repositoryExistsForUpdate(11L)).thenReturn(false);
    when(credentials.activeCredentialIdByRef("owner-1")).thenReturn(Optional.of(50L));

    OwnerCredentialMetadata stored =
        vault.putOwnerToken(1L, " Owner PAT ", "desc", "ghp_owner_token", null, 9L);
    assertThat(stored.ownerId()).isEqualTo(1L);
    assertThat(stored.name()).isEqualTo("Owner");
    verify(credentials).upsertRepositoryBinding(eq(10L), eq(50L), any(UUID.class));
    verify(credentials).updateOwnerMetadata(eq(50L), eq(1L), eq("Owner PAT"), eq("desc"), eq(9L));
  }

  @Test
  void blankOwnerDescriptionBecomesNullAndTokenBoundsAreEnforced() {
    when(credentials.lockActiveOwnerCredential(4L)).thenReturn(Optional.empty());
    when(credentials.lockCredentialByRef("owner-4")).thenReturn(lockHandle(60L, 0L, null));
    when(credentials.activeOwnerCredential(4L)).thenReturn(Optional.of(ownerActive(4L, 1L)));
    when(credentials.repositoryIdsForOwner(4L)).thenReturn(List.of());
    when(credentials.activeCredentialIdByRef("owner-4")).thenReturn(Optional.of(60L));

    vault.putOwnerToken(4L, "Owner", "   ", "ghp_blank_desc_token", null, 2L);
    verify(credentials).updateOwnerMetadata(eq(60L), eq(4L), eq("Owner"), eq(null), eq(2L));

    assertThatThrownBy(() -> vault.putOwnerToken(5L, "Owner", null, null, null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid credential");
    assertThatThrownBy(() -> vault.putOwnerToken(5L, "Owner", null, "   ", null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid credential");
    assertThatThrownBy(
            () -> vault.putOwnerToken(5L, "Owner", null, "ghp token with space", null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid credential");
    assertThatThrownBy(() -> vault.putOwnerToken(5L, "Owner", null, "x".repeat(4097), null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Invalid credential");
  }

  @Test
  void replaceRevokeAndAttachOwnerCredential() {
    LockedCredentialRow locked = ownerRow();
    when(credentials.lockActiveOwnerCredential(2L)).thenReturn(Optional.of(locked));
    when(credentials.activeOwnerCredential(2L)).thenReturn(Optional.of(ownerActive(2L, 2L)));
    when(credentials.repositoryIdsForOwner(2L)).thenReturn(List.of());
    when(credentials.activeCredentialIdByRef("owner-2")).thenReturn(Optional.of(70L));
    OwnerCredentialMetadata replaced = vault.replaceOwnerToken(2L, "ghp_replace", null, 1L);
    assertThat(replaced.version()).isEqualTo(2L);

    when(credentials.lockActiveOwnerCredential(2L)).thenReturn(Optional.of(locked));
    assertThat(vault.revokeOwnerToken(2L)).isTrue();
    verify(collectionWork).cancelForCredentialRef("owner-2");
    verify(collectionWork).cancelForOwnerRepositories(2L);
    verify(credentials).clearBindingsForCredential(70L);
    when(credentials.lockActiveOwnerCredential(2L)).thenReturn(Optional.empty());
    assertThat(vault.revokeOwnerToken(2L)).isFalse();

    LockedCredentialRow attachRow = lockedRow("legacy", 80L, 1L, null, false);
    when(credentials.lockActiveOwnerCredential(3L)).thenReturn(Optional.empty());
    when(credentials.lockCredentialRowByRef("legacy")).thenReturn(Optional.of(attachRow));
    when(credentials.activeOwnerCredential(3L)).thenReturn(Optional.of(ownerActive(3L, 2L)));
    when(credentials.repositoryIdsForOwner(3L)).thenReturn(List.of());
    when(credentials.activeCredentialIdByRef("legacy")).thenReturn(Optional.of(80L));
    OwnerCredentialMetadata attached =
        vault.attachOwnerToExistingRef(3L, "legacy", "Legacy", " note ", 1L);
    assertThat(attached.ref()).isEqualTo("owner-3");
  }

  @Test
  void scopeBindsDefaultRefAndDiscoveryScopeReusesContext() {
    ReflectionTestUtils.setField(vault, "defaultRef", "default-cred");
    when(credentials.repositoryBindingCount(55L)).thenReturn(0L);
    when(credentials.repositoryExistsForUpdate(55L)).thenReturn(true);
    when(credentials.activeCredentialIdByRef("default-cred")).thenReturn(Optional.of(5L));
    RepositoryCredentialBinding binding =
        new RepositoryCredentialBinding(UUID.randomUUID(), "default-cred");
    when(credentials.activeRepositoryBinding(55L)).thenReturn(List.of(binding), List.of(binding));

    AuthorizationScope scope = vault.scope(55L);
    assertThat(scope.credentialRef()).isEqualTo("default-cred");

    when(credentials.lockActiveCredentialIdByRef("disc-ref")).thenReturn(Optional.of(88L));
    when(credentials.discoveryScopes(88L)).thenReturn(List.of());
    AuthorizationScope created = vault.discoveryScope("disc-ref");
    verify(credentials).insertDiscoveryScope(eq(88L), any(UUID.class));

    UUID existing = UUID.randomUUID();
    when(credentials.discoveryScopes(88L)).thenReturn(List.of(existing));
    AuthorizationScope reused = vault.discoveryScope("disc-ref");
    assertThat(reused.context()).isEqualTo(existing.toString());
  }

  @Test
  void resolveLeaseDecryptsWithinDeadline() {
    UUID jobId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    UUID context = UUID.randomUUID();
    String ref = "owner-9";
    String token = "ghp_lease_token_value";
    var encrypted = encryption.encrypt(ref, 3L, token);
    Instant deadline = clock.instant().plus(Duration.ofHours(1));
    CredentialLeaseRow row =
        new CredentialLeaseRow(
            context,
            ref,
            "quota",
            3L,
            encrypted.keyId(),
            encrypted.nonce(),
            encrypted.ciphertext(),
            clock.instant().plus(Duration.ofDays(30)),
            deadline);
    when(credentials.resolveLeaseRows(jobId, attemptId, "node-a")).thenReturn(List.of(row));

    var lease =
        vault.resolve("node-a", new CredentialRequest(CollectorProtocol.VERSION, jobId, attemptId));
    assertThat(lease.credentialRef()).isEqualTo(ref);
    assertThat(lease.token()).isEqualTo(token);
    assertThat(lease.cacheValidUntil()).isBeforeOrEqualTo(deadline);

    when(credentials.resolveLeaseRows(jobId, attemptId, "node-a")).thenReturn(List.of());
    assertThatThrownBy(() ->
            vault.resolve(
                "node-a", new CredentialRequest(CollectorProtocol.VERSION, jobId, attemptId)))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("not authorized");
  }

  @Test
  void findOwnerMetadataDelegatesToTypedRepositoryRow() {
    OwnerCredentialMetadata row = ownerActive(4L, 2L);
    when(credentials.activeOwnerCredential(4L)).thenReturn(Optional.of(row));
    assertThat(vault.findActiveOwnerCredential(4L)).containsSame(row);
  }

  @Test
  void attachOwnerRejectsRevokedAndForeignOwnedCredentials() {
    when(credentials.lockActiveOwnerCredential(3L)).thenReturn(Optional.empty());
    when(credentials.lockCredentialRowByRef("revoked"))
        .thenReturn(Optional.of(lockedRow("revoked", 81L, 1L, null, true)));
    assertThatThrownBy(() -> vault.attachOwnerToExistingRef(3L, "revoked", "Legacy", null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Active credential");

    when(credentials.lockCredentialRowByRef("foreign"))
        .thenReturn(Optional.of(lockedRow("foreign", 82L, 1L, 99L, false)));
    assertThatThrownBy(() -> vault.attachOwnerToExistingRef(3L, "foreign", "Legacy", null, 1L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("another owner");
    verify(credentials, never()).updateOwnerMetadata(anyLong(), anyLong(), any(), any(), any());
  }

  @Test
  void revokeOwnerTokenRollsBackWhenCollectionCancelFails() {
    LockedCredentialRow locked = ownerRow();
    when(credentials.lockActiveOwnerCredential(2L)).thenReturn(Optional.of(locked));
    doThrow(new IllegalStateException("cancel failed"))
        .when(collectionWork)
        .cancelForCredentialRef("owner-2");

    assertThatThrownBy(() -> vault.revokeOwnerToken(2L))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("cancel failed");
    verify(credentials, never()).revokeByRef(anyString());
    verify(credentials, never()).clearBindingsForCredential(anyLong());
  }

  private static CredentialLockHandle lockHandle(long id, long version, String quotaIdentity) {
    return new CredentialLockHandle(id, version, quotaIdentity);
  }

  private static LockedCredentialRow lockedRow(
      String ref, long id, long version, Long ownerId, boolean revoked) {
    return new LockedCredentialRow(
        id, ref, ownerId, null, "Owner", null, version, revoked, null, null);
  }

  private static LockedCredentialRow ownerRow() {
    return lockedRow("owner-2", 70L, 1L, 2L, false);
  }

  private static OwnerCredentialMetadata ownerActive(long ownerId, long version) {
    return new OwnerCredentialMetadata(
        "owner-" + ownerId, ownerId, "Owner", null, version, false, null, ownerId);
  }
}
