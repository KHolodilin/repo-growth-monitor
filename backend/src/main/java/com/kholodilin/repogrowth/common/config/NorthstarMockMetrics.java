package com.kholodilin.repogrowth.common.config;

import java.util.List;

/** Deterministic metric formulas for the northstar mock seed. */
final class NorthstarMockMetrics {

  private static final List<List<String>> DIRECTORY_TOPIC_BUNDLES =
      List.of(
          List.of("observability", "metrics", "ops"),
          List.of("data", "etl", "pipeline"),
          List.of("cache", "cdn", "edge"),
          List.of("security", "secrets", "iam"),
          List.of("charts", "kpi", "ui"),
          List.of("search", "ranking", "index"),
          List.of("agent", "fleet", "runtime"),
          List.of("schema", "codegen", "api"),
          List.of("audit", "ledger", "compliance"),
          List.of("messaging", "events", "queue"));

  private NorthstarMockMetrics() {}

  static int viewsFor(int repoOrdinal, int dayIndex) {
    return 40 + repoOrdinal * 19 + dayIndex * 3;
  }

  static int clonesFor(int repoOrdinal, int dayIndex) {
    return 2 + repoOrdinal + (dayIndex % 5);
  }

  static int referrerViews(int repoOrdinal, int dayIndex, int referrerIndex) {
    int base =
        switch (referrerIndex) {
          case 0 -> 40 + repoOrdinal * 3;
          case 1 -> 25 + repoOrdinal * 2;
          case 2 -> 10 + repoOrdinal;
          case 3 -> 5 + (repoOrdinal % 5);
          default -> 8 + repoOrdinal;
        };
    return Math.max(1, base + dayIndex / 3);
  }

  static int referrerUniques(int repoOrdinal, int dayIndex, int referrerIndex) {
    int base =
        switch (referrerIndex) {
          case 0 -> 20 + repoOrdinal;
          case 1 -> 12 + repoOrdinal;
          case 2 -> 6 + (repoOrdinal % 4);
          case 3 -> 3;
          default -> 4;
        };
    return Math.max(
        1, Math.min(referrerViews(repoOrdinal, dayIndex, referrerIndex), base + dayIndex / 5));
  }

  static int pathViews(int repoOrdinal, int dayIndex, int pathIndex) {
    int base =
        switch (pathIndex) {
          case 0 -> 50 + repoOrdinal * 4;
          case 1 -> 18 + repoOrdinal;
          case 2 -> 7 + repoOrdinal;
          default -> 3;
        };
    return Math.max(1, base + dayIndex / 4);
  }

  static int pathUniques(int repoOrdinal, int dayIndex, int pathIndex) {
    int base =
        switch (pathIndex) {
          case 0 -> 22 + repoOrdinal;
          case 1 -> 10;
          case 2 -> 5;
          default -> 2;
        };
    return Math.max(1, Math.min(pathViews(repoOrdinal, dayIndex, pathIndex), base + dayIndex / 6));
  }

  static int rankFor(int repoOrdinal, int dayIndex, int seriesOffset) {
    return Math.min(50, Math.max(1, 35 - dayIndex + (repoOrdinal % 6) + seriesOffset * 2));
  }

  static int nearestStarThreshold(int stars) {
    if (stars >= 100) {
      return 100;
    }
    if (stars >= 50) {
      return 50;
    }
    return 10;
  }

  static String directoryOwnerLogin(int index) {
    return "atlas-%02d".formatted(index + 1);
  }

  static List<String> directoryTopics(int ownerIndex, int repoIndex) {
    List<String> bundle =
        DIRECTORY_TOPIC_BUNDLES.get((ownerIndex + repoIndex) % DIRECTORY_TOPIC_BUNDLES.size());
    return List.copyOf(bundle);
  }
}
