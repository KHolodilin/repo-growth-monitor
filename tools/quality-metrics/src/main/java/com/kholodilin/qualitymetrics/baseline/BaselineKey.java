package com.kholodilin.qualitymetrics.baseline;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Objects;

/** Baseline lookup key: source SHA + module + schema + methodology fingerprint. */
public final class BaselineKey {
  public static final String SCHEMA_VERSION = "1";

  private final String sourceSha;
  private final String module;
  private final String schemaVersion;
  private final String fingerprint;

  public BaselineKey(String sourceSha, String module, String schemaVersion, String fingerprint) {
    this.sourceSha = Objects.requireNonNull(sourceSha);
    this.module = Objects.requireNonNull(module);
    this.schemaVersion = Objects.requireNonNull(schemaVersion);
    this.fingerprint = Objects.requireNonNull(fingerprint);
  }

  public String sourceSha() {
    return sourceSha;
  }

  public String module() {
    return module;
  }

  public String schemaVersion() {
    return schemaVersion;
  }

  public String fingerprint() {
    return fingerprint;
  }

  public String cacheFileName() {
    return module + "-" + shortSha(sourceSha) + "-" + shortSha(fingerprint) + ".json";
  }

  public static String fingerprintOf(
      String jacocoVersion,
      String pitVersion,
      String pmdVersion,
      String scope,
      String exclusions,
      String testMode) {
    String raw =
        String.join(
            "|",
            nullToEmpty(jacocoVersion),
            nullToEmpty(pitVersion),
            nullToEmpty(pmdVersion),
            nullToEmpty(scope),
            nullToEmpty(exclusions),
            nullToEmpty(testMode));
    return sha256(raw);
  }

  private static String nullToEmpty(String v) {
    return v == null ? "" : v;
  }

  private static String shortSha(String value) {
    return value.length() <= 12 ? value : value.substring(0, 12);
  }

  private static String sha256(String raw) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
