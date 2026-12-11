package com.kholodilin.repogrowth.credentials.model;

/** Opaque encrypted credential material — no secret content in toString. */
public record EncryptedCredential(String keyId, byte[] nonce, byte[] ciphertext) {
  public EncryptedCredential {
    nonce = nonce.clone();
    ciphertext = ciphertext.clone();
  }

  @Override
  public byte[] nonce() {
    return nonce.clone();
  }

  @Override
  public byte[] ciphertext() {
    return ciphertext.clone();
  }

  @Override
  public String toString() {
    return "EncryptedCredential[REDACTED]";
  }
}
