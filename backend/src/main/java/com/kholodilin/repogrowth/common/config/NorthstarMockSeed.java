package com.kholodilin.repogrowth.common.config;

import com.kholodilin.repogrowth.common.model.northstar.NorthstarFixtureGenerator;
import com.kholodilin.repogrowth.common.service.NorthstarSeedService;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Thin startup runner that materializes the deterministic {@code northstar} mock fixture when
 * {@code rgm.mock.seed-northstar=true}. Constants and static formula facades stay here for backward
 * compatibility with {@code OwnerGitHubAccessMockSeed} and existing tests.
 */
@Component
@Order(150)
@ConditionalOnProperty(name = "rgm.mock.seed-northstar", havingValue = "true")
public class NorthstarMockSeed implements ApplicationRunner {

  public static final String OWNER_LOGIN = NorthstarFixtureGenerator.OWNER_LOGIN;
  public static final long OWNER_GITHUB_ID = NorthstarFixtureGenerator.OWNER_GITHUB_ID;
  public static final int TRAFFIC_DAYS = NorthstarFixtureGenerator.TRAFFIC_DAYS;

  /** Second mock owner for owner-admin UI without a token (admin2 only — not shared). */
  public static final String ORBIT_OWNER_LOGIN = NorthstarFixtureGenerator.ORBIT_OWNER_LOGIN;

  public static final long ORBIT_OWNER_GITHUB_ID = NorthstarFixtureGenerator.ORBIT_OWNER_GITHUB_ID;
  public static final long ORBIT_REPO_GITHUB_ID_BASE =
      NorthstarFixtureGenerator.ORBIT_REPO_GITHUB_ID_BASE;

  /**
   * Third mock owner for {@code admin}'s Switch-owner demo. Kept exclusive to admin so orbit's
   * empty token path for admin2 cannot clear admin's northstar connection.
   */
  public static final String QUASAR_OWNER_LOGIN = NorthstarFixtureGenerator.QUASAR_OWNER_LOGIN;

  public static final long QUASAR_OWNER_GITHUB_ID =
      NorthstarFixtureGenerator.QUASAR_OWNER_GITHUB_ID;
  public static final long QUASAR_REPO_GITHUB_ID_BASE =
      NorthstarFixtureGenerator.QUASAR_REPO_GITHUB_ID_BASE;

  /**
   * Max GitHub login length (39) owner used for visual truncation of owner chrome + long repo
   * names.
   */
  public static final String LONG_LOGIN_OWNER = NorthstarFixtureGenerator.LONG_LOGIN_OWNER;

  public static final long LONG_LOGIN_OWNER_GITHUB_ID =
      NorthstarFixtureGenerator.LONG_LOGIN_OWNER_GITHUB_ID;
  public static final long LONG_LOGIN_REPO_GITHUB_ID_BASE =
      NorthstarFixtureGenerator.LONG_LOGIN_REPO_GITHUB_ID_BASE;
  public static final int LONG_LOGIN_REPO_COUNT = NorthstarFixtureGenerator.LONG_LOGIN_REPO_COUNT;

  /** Extra published owners for public homepage directory pagination tests. */
  public static final int DIRECTORY_OWNER_COUNT = NorthstarFixtureGenerator.DIRECTORY_OWNER_COUNT;

  public static final long DIRECTORY_OWNER_GITHUB_ID_BASE =
      NorthstarFixtureGenerator.DIRECTORY_OWNER_GITHUB_ID_BASE;
  public static final long DIRECTORY_REPO_GITHUB_ID_BASE =
      NorthstarFixtureGenerator.DIRECTORY_REPO_GITHUB_ID_BASE;

  private final NorthstarSeedService seedService;
  private final Clock clock;

  public NorthstarMockSeed(NorthstarSeedService seedService, Clock clock) {
    this.seedService = seedService;
    this.clock = clock;
  }

  @Override
  public void run(ApplicationArguments args) {
    Objects.requireNonNull(clock, "clock");
    seedService.seedFullFixture();
  }

  /** Matches WireMock northstar view scale: base grows by repo ordinal and day. */
  public static int viewsFor(int repoOrdinal, int dayIndex) {
    return NorthstarFixtureGenerator.viewsFor(repoOrdinal, dayIndex);
  }

  public static int clonesFor(int repoOrdinal, int dayIndex) {
    return NorthstarFixtureGenerator.clonesFor(repoOrdinal, dayIndex);
  }

  /** Aligns with WireMock northstar-referrers.json base counts, nudged by day. */
  public static int referrerViews(int repoOrdinal, int dayIndex, int referrerIndex) {
    return NorthstarFixtureGenerator.referrerViews(repoOrdinal, dayIndex, referrerIndex);
  }

  public static int referrerUniques(int repoOrdinal, int dayIndex, int referrerIndex) {
    return NorthstarFixtureGenerator.referrerUniques(repoOrdinal, dayIndex, referrerIndex);
  }

  /** Aligns with WireMock northstar-paths.json base counts, nudged by day. */
  public static int pathViews(int repoOrdinal, int dayIndex, int pathIndex) {
    return NorthstarFixtureGenerator.pathViews(repoOrdinal, dayIndex, pathIndex);
  }

  public static int pathUniques(int repoOrdinal, int dayIndex, int pathIndex) {
    return NorthstarFixtureGenerator.pathUniques(repoOrdinal, dayIndex, pathIndex);
  }

  /** Rank improves over the 30d window and stays inside the default Top-50 limit. */
  public static int rankFor(int repoOrdinal, int dayIndex, int seriesOffset) {
    return NorthstarFixtureGenerator.rankFor(repoOrdinal, dayIndex, seriesOffset);
  }

  public static int nearestStarThreshold(int stars) {
    return NorthstarFixtureGenerator.nearestStarThreshold(stars);
  }

  /** Deterministic public directory login: {@code atlas-01} … {@code atlas-30}. */
  public static String directoryOwnerLogin(int index) {
    return NorthstarFixtureGenerator.directoryOwnerLogin(index);
  }

  public static List<String> directoryTopics(int ownerIndex, int repoIndex) {
    return NorthstarFixtureGenerator.directoryTopics(ownerIndex, repoIndex);
  }

  public static boolean seedContributorsForOwner(String ownerLogin) {
    return NorthstarFixtureGenerator.seedContributorsForOwner(ownerLogin);
  }

  public static String longLoginRepoName(int index) {
    return NorthstarFixtureGenerator.longLoginRepoName(index);
  }

  public static int contributorCount(long githubId) {
    return NorthstarFixtureGenerator.contributorCount(githubId);
  }
}
