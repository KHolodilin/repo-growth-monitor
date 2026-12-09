package com.kholodilin.repogrowth.common.model;

/**
 * Stable GitHub ids / logins for the standard UI demo catalog (SQL fixtures). Replaces the former
 * NorthstarMockSeed / NorthstarFixtureGenerator public constants for tests and mock bootstrap.
 */
public final class DemoUiIds {

  public static final String OWNER_LOGIN = "northstar";
  public static final long OWNER_GITHUB_ID = 90_042L;
  public static final int TRAFFIC_DAYS = 30;

  public static final String ORBIT_OWNER_LOGIN = "orbit";
  public static final long ORBIT_OWNER_GITHUB_ID = 90_050L;
  public static final long ORBIT_REPO_GITHUB_ID_BASE = 90_051L;

  public static final String QUASAR_OWNER_LOGIN = "quasar";
  public static final long QUASAR_OWNER_GITHUB_ID = 90_060L;
  public static final long QUASAR_REPO_GITHUB_ID_BASE = 90_061L;

  public static final String LONG_LOGIN_OWNER = "visual-truncation-owner-aaaaaaaaaaaaaaa";
  public static final long LONG_LOGIN_OWNER_GITHUB_ID = 91_100L;
  public static final long LONG_LOGIN_REPO_GITHUB_ID_BASE = 91_101L;
  public static final int LONG_LOGIN_REPO_COUNT = 10;

  public static final int DIRECTORY_OWNER_COUNT = 30;
  public static final long DIRECTORY_OWNER_GITHUB_ID_BASE = 92_001L;
  public static final long DIRECTORY_REPO_GITHUB_ID_BASE = 93_001L;

  public static final int UI_REPOSITORY_COUNT = 71;

  private DemoUiIds() {}

  /** Deterministic public directory login: {@code atlas-01} … {@code atlas-30}. */
  public static String directoryOwnerLogin(int index) {
    return "atlas-%02d".formatted(index + 1);
  }
}
