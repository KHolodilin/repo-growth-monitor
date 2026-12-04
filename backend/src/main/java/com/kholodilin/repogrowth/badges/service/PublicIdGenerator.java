package com.kholodilin.repogrowth.badges.service;

import java.security.SecureRandom;
import java.util.HexFormat;

public final class PublicIdGenerator {
  private static final SecureRandom RANDOM = new SecureRandom();

  private PublicIdGenerator() {}

  public static String next() {
    byte[] bytes = new byte[12];
    RANDOM.nextBytes(bytes);
    return HexFormat.of().formatHex(bytes);
  }
}
