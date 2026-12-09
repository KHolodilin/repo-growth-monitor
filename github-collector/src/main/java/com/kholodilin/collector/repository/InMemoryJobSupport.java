package com.kholodilin.collector.repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

/** Shared validation and hashing helpers for the in-memory job queue. */
public final class InMemoryJobSupport {
  private InMemoryJobSupport() {}

  public static String owner(String value) {
    if (value == null || value.isBlank() || value.length() > 128) {
      throw new IllegalArgumentException("Invalid owner");
    }
    return value;
  }

  public static long millis(Duration duration) {
    long ms = duration.toMillis();
    if (ms <= 0 || ms > 3_600_000) {
      throw new IllegalArgumentException("Lease must be 1ms..1h");
    }
    return ms;
  }

  public static String hash(String payload, String destination, Instant deadline) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      md.update(payload.getBytes(StandardCharsets.UTF_8));
      md.update((byte) 0);
      md.update(destination.getBytes(StandardCharsets.UTF_8));
      md.update((byte) 0);
      md.update(Long.toString(deadline.toEpochMilli()).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(md.digest());
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  public static int utf8(String value) {
    return value == null ? 0 : value.getBytes(StandardCharsets.UTF_8).length;
  }
}
