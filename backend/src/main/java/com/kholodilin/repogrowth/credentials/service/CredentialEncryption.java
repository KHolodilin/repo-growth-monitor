package com.kholodilin.repogrowth.credentials.service;

import com.kholodilin.repogrowth.credentials.model.CredentialVaultSettings;
import com.kholodilin.repogrowth.credentials.model.EncryptedCredential;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** AES-256-GCM with per-write random nonce and row-bound authenticated metadata. */
@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "rgm.credentials.enabled", havingValue = "true")
public final class CredentialEncryption {

  private final CredentialVaultSettings settings;
  private final Map<String, SecretKeySpec> keys = new HashMap<>();
  private final SecureRandom random = new SecureRandom();
  private volatile boolean loaded;

  private void ensureKeys() {
    if (loaded) {
      return;
    }
    synchronized (this) {
      if (loaded) {
        return;
      }
      settings
          .encryptionKeys()
          .forEach((id, encoded) -> {
            byte[] key;
            try {
              key = Base64.getDecoder().decode(encoded);
            } catch (IllegalArgumentException e) {
              throw new IllegalArgumentException("Invalid encryption key encoding");
            }
            if (!id.matches("[A-Za-z0-9_-]{1,64}") || key.length != 32)
              throw new IllegalArgumentException("AES-256 keys and valid key IDs are required");
            keys.put(id, new SecretKeySpec(key, "AES"));
            Arrays.fill(key, (byte) 0);
          });
      loaded = true;
    }
  }

  private String activeKey() {
    return settings.activeKeyId();
  }

  private byte[] aad(String ref, long version, String keyId) {
    return ("rgm-github:" + ref + ":" + version + ":" + keyId).getBytes(StandardCharsets.UTF_8);
  }

  public EncryptedCredential encrypt(String ref, long version, String secret) {
    ensureKeys();
    String activeKey = activeKey();
    byte[] nonce = new byte[12];
    random.nextBytes(nonce);
    byte[] plain = secret.getBytes(StandardCharsets.UTF_8);
    try {
      var cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, keys.get(activeKey), new GCMParameterSpec(128, nonce));
      cipher.updateAAD(aad(ref, version, activeKey));
      return new EncryptedCredential(activeKey, nonce, cipher.doFinal(plain));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Credential encryption unavailable");
    } finally {
      Arrays.fill(plain, (byte) 0);
    }
  }

  public String decrypt(String ref, long version, EncryptedCredential value) {
    ensureKeys();
    if (!keys.containsKey(value.keyId()))
      throw new IllegalStateException("Credential encryption key unavailable");
    byte[] plain = null;
    try {
      var cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.DECRYPT_MODE, keys.get(value.keyId()), new GCMParameterSpec(128, value.nonce()));
      cipher.updateAAD(aad(ref, version, value.keyId()));
      plain = cipher.doFinal(value.ciphertext());
      return new String(plain, StandardCharsets.UTF_8);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Credential decryption unavailable");
    } finally {
      if (plain != null) Arrays.fill(plain, (byte) 0);
    }
  }
}
