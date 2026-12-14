package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.*;

import com.kholodilin.repogrowth.credentials.model.CredentialMetadata;
import com.kholodilin.repogrowth.credentials.model.CredentialVaultSettings;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class CredentialEncryptionTest {
  @Test
  void vaultMetadataCopiesCredentialMetadataFields() {
    var metadata =
        CredentialVault.Metadata.from(
            new CredentialMetadata(
                "ref", 3L, false, Instant.parse("2026-01-01T00:00:00Z"), "quota"));
    assertThat(metadata.ref()).isEqualTo("ref");
    assertThat(metadata.version()).isEqualTo(3L);
    assertThat(metadata.revoked()).isFalse();
    assertThat(metadata.quotaIdentity()).isEqualTo("quota");
  }

  String key(int marker) {
    byte[] bytes = new byte[32];
    Arrays.fill(bytes, (byte) marker);
    return Base64.getEncoder().encodeToString(bytes);
  }

  @Test
  void authenticatedEncryptionUsesRandomNoncesAndBindsRefVersionAndKeyId() {
    var settings = new CredentialVaultSettings(true, "key-a", Map.of("key-a", key(1)), null);
    var encryption = new CredentialEncryption(settings);
    var a = encryption.encrypt("github-main", 1, "github-secret");
    var b = encryption.encrypt("github-main", 1, "github-secret");
    assertThat(a.nonce()).isNotEqualTo(b.nonce());
    assertThat(encryption.decrypt("github-main", 1, a)).isEqualTo("github-secret");
    assertThatThrownBy(() -> encryption.decrypt("other", 1, a))
        .isInstanceOf(IllegalStateException.class)
        .hasNoCause();
    assertThatThrownBy(() -> encryption.decrypt("github-main", 2, a))
        .isInstanceOf(IllegalStateException.class);
    byte[] altered = a.ciphertext();
    altered[0] ^= 1;
    assertThatThrownBy(() ->
            encryption.decrypt(
                "github-main", 1, new EncryptedCredential(a.keyId(), a.nonce(), altered)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(settings.toString()).doesNotContain(key(1));
    assertThat(a.toString()).doesNotContain("github-secret");
  }

  @Test
  void rejectsMalformedAndWrongSizedKeys() {
    assertThatThrownBy(() ->
            new CredentialEncryption(
                    new CredentialVaultSettings(true, "bad", Map.of("bad", "!!!"), null))
                .encrypt("ref", 1, "token"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("encoding");
    assertThatThrownBy(() ->
            new CredentialEncryption(
                    new CredentialVaultSettings(
                        true,
                        "short",
                        Map.of("short", Base64.getEncoder().encodeToString(new byte[16])),
                        null))
                .encrypt("ref", 1, "token"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("AES-256");
  }

  @Test
  void keyringRotationRetainsOldDecryptKeysAndFailsClosedIfKeyIsMissing() {
    var first =
        new CredentialEncryption(
            new CredentialVaultSettings(true, "old", Map.of("old", key(1)), null));
    var value = first.encrypt("ref", 1, "token");
    var rotated =
        new CredentialEncryption(
            new CredentialVaultSettings(true, "new", Map.of("old", key(1), "new", key(2)), null));
    assertThat(rotated.decrypt("ref", 1, value)).isEqualTo("token");
    assertThat(rotated.encrypt("ref", 2, "token2").keyId()).isEqualTo("new");
    var missing =
        new CredentialEncryption(
            new CredentialVaultSettings(true, "new", Map.of("new", key(2)), null));
    assertThatThrownBy(() -> missing.decrypt("ref", 1, value))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageNotContaining("token");
  }
}
