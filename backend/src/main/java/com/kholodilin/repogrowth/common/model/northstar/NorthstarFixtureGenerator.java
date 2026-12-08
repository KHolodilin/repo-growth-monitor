package com.kholodilin.repogrowth.common.model.northstar;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Pure deterministic northstar fixture catalog and metric formulas. Framework-free: no JDBC, SQL or
 * Spring.
 */
public final class NorthstarFixtureGenerator {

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

  private static final List<String> REFERRERS =
      List.of("github.com", "google.com", "chatgpt.com", "reddit.com", "Other");

  private static final List<String> DIRECTORY_LANGUAGES =
      List.of("Java", "Go", "Python", "TypeScript", "Rust");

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

  private static final List<NorthstarRepoSpec> NORTHSTAR_REPOS =
      List.of(
          northstarRepo(
              91_001L,
              "pulse-board",
              false,
              "Java",
              240,
              24,
              20,
              1,
              "observability",
              "dashboard",
              "metrics"),
          northstarRepo(
              91_002L,
              "signal-router",
              false,
              "Java",
              180,
              18,
              15,
              2,
              "kafka",
              "routing",
              "events"),
          northstarRepo(
              91_003L, "lake-ingest", false, "Python", 95, 9, 7, 3, "etl", "data", "batch"),
          northstarRepo(
              91_004L, "edge-cache", false, "Go", 310, 31, 28, 4, "cache", "cdn", "performance"),
          northstarRepo(
              91_005L, "trust-vault", true, "Java", 150, 15, 12, 2, "security", "secrets", "vault"),
          northstarRepo(
              91_006L,
              "schema-forge",
              false,
              "TypeScript",
              88,
              8,
              6,
              1,
              "schema",
              "codegen",
              "api"),
          northstarRepo(
              91_007L, "fleet-agent", false, "Go", 122, 12, 10, 2, "agent", "ops", "fleet"),
          northstarRepo(
              91_008L, "chart-kit", false, "TypeScript", 64, 6, 5, 1, "charts", "kpi", "ui"),
          northstarRepo(
              91_009L, "rank-engine", false, "Java", 205, 20, 17, 3, "search", "ranking", "topics"),
          northstarRepo(
              91_010L, "audit-ledger", false, "Java", 73, 7, 5, 1, "audit", "ledger", "compliance"),
          northstarRepo(
              91_011L,
              "long-named-northstar-primary-leaderboard-fixture-repository-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
              false,
              "Java",
              420,
              42,
              38,
              4,
              "truncation",
              "layout",
              "primary"),
          northstarRepo(
              91_012L,
              "long-named-northstar-secondary-leaderboard-fixture-repository-bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
              false,
              "TypeScript",
              400,
              40,
              36,
              3,
              "truncation",
              "layout",
              "secondary"));

  /** Full demo catalog: 71 rich repositories with contiguous ordinals. */
  public List<NorthstarCatalogEntry> fullCatalog() {
    List<NorthstarCatalogEntry> entries = new ArrayList<>();
    int ordinal = 0;
    for (NorthstarRepoSpec spec : NORTHSTAR_REPOS) {
      entries.add(new NorthstarCatalogEntry(OWNER_GITHUB_ID, OWNER_LOGIN, spec, ordinal++));
    }
    for (NorthstarRepoSpec spec : longLoginRepos()) {
      entries.add(
          new NorthstarCatalogEntry(LONG_LOGIN_OWNER_GITHUB_ID, LONG_LOGIN_OWNER, spec, ordinal++));
    }
    for (NorthstarRepoSpec spec :
        lightweightRepos(ORBIT_OWNER_LOGIN, ORBIT_REPO_GITHUB_ID_BASE, "beacon", "relay")) {
      entries.add(
          new NorthstarCatalogEntry(ORBIT_OWNER_GITHUB_ID, ORBIT_OWNER_LOGIN, spec, ordinal++));
    }
    for (NorthstarRepoSpec spec :
        lightweightRepos(QUASAR_OWNER_LOGIN, QUASAR_REPO_GITHUB_ID_BASE, "nova", "pulse")) {
      entries.add(
          new NorthstarCatalogEntry(QUASAR_OWNER_GITHUB_ID, QUASAR_OWNER_LOGIN, spec, ordinal++));
    }
    for (NorthstarCatalogEntry entry : directoryEntries(ordinal)) {
      entries.add(entry);
    }
    return List.copyOf(entries);
  }

  /** Streams the full catalog without materializing intermediate owner blobs. */
  public Stream<NorthstarCatalogEntry> streamFullCatalog() {
    return fullCatalog().stream();
  }

  public List<NorthstarTrafficDay> trafficDays(int ordinal, LocalDate today, int trafficDays) {
    List<NorthstarTrafficDay> days = new ArrayList<>(trafficDays);
    for (int dayIndex = 0; dayIndex < trafficDays; dayIndex++) {
      LocalDate date = today.minusDays(trafficDays - 1L - dayIndex);
      int views = viewsFor(ordinal, dayIndex);
      int visitors = Math.max(1, views * 2 / 5);
      int clones = clonesFor(ordinal, dayIndex);
      int cloners = Math.max(1, clones * 2 / 3);
      days.add(new NorthstarTrafficDay(date, views, visitors, clones, cloners));
    }
    return List.copyOf(days);
  }

  public List<NorthstarStatsDay> statsDays(
      NorthstarRepoSpec spec, LocalDate today, int trafficDays) {
    List<NorthstarStatsDay> days = new ArrayList<>(trafficDays);
    for (int dayIndex = 0; dayIndex < trafficDays; dayIndex++) {
      LocalDate date = today.minusDays(trafficDays - 1L - dayIndex);
      int stars = Math.max(1, spec.stars() - (trafficDays - 1 - dayIndex));
      int watchers = Math.max(1, spec.watchers() - (trafficDays - 1 - dayIndex) / 5);
      int forks = Math.max(0, spec.forks() - (trafficDays - 1 - dayIndex) / 7);
      days.add(
          new NorthstarStatsDay(
              date, stars, watchers, forks, spec.openIssues(), Math.max(1, spec.watchers() / 3)));
    }
    return List.copyOf(days);
  }

  public List<NorthstarContributorDay> contributorDays(
      NorthstarRepoSpec spec, LocalDate today, int trafficDays) {
    if (!seedContributorsForOwner(spec.ownerLogin())) {
      return List.of();
    }
    int contributors = contributorCount(spec.githubId());
    List<String> logins = new ArrayList<>(contributors);
    for (int i = 1; i <= contributors; i++) {
      logins.add("contrib-" + i);
    }
    List<String> fixedLogins = List.copyOf(logins);
    List<NorthstarContributorDay> days = new ArrayList<>(trafficDays);
    for (int dayIndex = 0; dayIndex < trafficDays; dayIndex++) {
      LocalDate date = today.minusDays(trafficDays - 1L - dayIndex);
      days.add(new NorthstarContributorDay(date, contributors, fixedLogins));
    }
    return List.copyOf(days);
  }

  public List<NorthstarReferrerSnapshot> referrerSnapshots(
      int ordinal, LocalDate today, int trafficDays) {
    List<NorthstarReferrerSnapshot> rows = new ArrayList<>(trafficDays * REFERRERS.size());
    for (int dayIndex = 0; dayIndex < trafficDays; dayIndex++) {
      LocalDate date = today.minusDays(trafficDays - 1L - dayIndex);
      Instant snapshotAt = date.atTime(LocalTime.of(10, 15)).toInstant(ZoneOffset.UTC);
      for (int i = 0; i < REFERRERS.size(); i++) {
        rows.add(
            new NorthstarReferrerSnapshot(
                date,
                snapshotAt,
                REFERRERS.get(i),
                referrerViews(ordinal, dayIndex, i),
                referrerUniques(ordinal, dayIndex, i)));
      }
    }
    return List.copyOf(rows);
  }

  public List<NorthstarPathSnapshot> pathSnapshots(
      NorthstarRepoSpec spec, int ordinal, LocalDate today, int trafficDays) {
    String full = spec.ownerLogin() + "/" + spec.name();
    List<NorthstarPathSnapshot> rows = new ArrayList<>(trafficDays * 4);
    for (int dayIndex = 0; dayIndex < trafficDays; dayIndex++) {
      LocalDate date = today.minusDays(trafficDays - 1L - dayIndex);
      Instant snapshotAt = date.atTime(LocalTime.of(10, 15)).toInstant(ZoneOffset.UTC);
      rows.add(
          pathRow(
              date,
              snapshotAt,
              "/" + full,
              spec.name(),
              pathViews(ordinal, dayIndex, 0),
              pathUniques(ordinal, dayIndex, 0),
              false));
      rows.add(
          pathRow(
              date,
              snapshotAt,
              "/" + full + "/blob/main/README.md",
              "README",
              pathViews(ordinal, dayIndex, 1),
              pathUniques(ordinal, dayIndex, 1),
              false));
      rows.add(
          pathRow(
              date,
              snapshotAt,
              "/" + full + "/issues",
              "Issues",
              pathViews(ordinal, dayIndex, 2),
              pathUniques(ordinal, dayIndex, 2),
              false));
      rows.add(
          pathRow(
              date,
              snapshotAt,
              "/" + full + "/graphs/traffic",
              "Traffic",
              pathViews(ordinal, dayIndex, 3),
              pathUniques(ordinal, dayIndex, 3),
              true));
    }
    return List.copyOf(rows);
  }

  public List<NorthstarSearchQuerySpec> searchQueries(NorthstarRepoSpec spec) {
    String primaryTopic = spec.topics().getFirst();
    return List.of(
        new NorthstarSearchQuerySpec(
            "Primary", primaryTopic + " " + spec.language().toLowerCase() + " stars:>10", 0),
        new NorthstarSearchQuerySpec(
            "Discovery", "topic:" + primaryTopic + " language:" + spec.language(), 1));
  }

  public List<NorthstarTopicWatchSpec> topicWatches(NorthstarRepoSpec spec) {
    List<NorthstarTopicWatchSpec> watches = new ArrayList<>(spec.topics().size() * 2);
    for (String topic : spec.topics()) {
      watches.add(new NorthstarTopicWatchSpec(topic, null, 0));
      watches.add(new NorthstarTopicWatchSpec(topic, spec.language(), 1));
    }
    return List.copyOf(watches);
  }

  public List<NorthstarRankDay> rankDays(
      int ordinal, LocalDate today, int trafficDays, int seriesOffset) {
    List<NorthstarRankDay> days = new ArrayList<>(trafficDays);
    for (int dayIndex = 0; dayIndex < trafficDays; dayIndex++) {
      LocalDate date = today.minusDays(trafficDays - 1L - dayIndex);
      Instant snapshotAt = date.atTime(LocalTime.of(9, 30)).toInstant(ZoneOffset.UTC);
      int position = rankFor(ordinal, dayIndex, seriesOffset);
      int total = 80 + ordinal * 7 + seriesOffset * 11;
      days.add(new NorthstarRankDay(date, snapshotAt, total, position));
    }
    return List.copyOf(days);
  }

  public List<NorthstarGrowthEvent> growthEvents(
      NorthstarRepoSpec spec, int ordinal, LocalDate today) {
    String html = "https://github.com/" + spec.ownerLogin() + "/" + spec.name();
    String idPrefix = spec.ownerLogin() + ":" + spec.githubId();
    List<NorthstarGrowthEvent> events = new ArrayList<>();
    events.add(
        event(
            today.minusDays(28),
            "DISCOVERABILITY",
            "README_SIGNIFICANTLY_CHANGED",
            "README significantly changed",
            "Seeded README refresh for " + spec.ownerLogin() + "/" + spec.name(),
            html,
            "GITHUB",
            idPrefix + ":readme"));
    events.add(
        event(
            today.minusDays(21),
            "DISCOVERABILITY",
            "TOPICS_CHANGED",
            "Repository topics changed",
            String.join(", ", spec.topics()),
            html,
            "GITHUB",
            idPrefix + ":topics"));
    events.add(
        event(
            today.minusDays(14),
            "RELEASE",
            "RELEASE_PUBLISHED",
            "Release v1." + (ordinal % 20) + ".0",
            "v1." + (ordinal % 20) + ".0",
            html + "/releases/tag/v1." + (ordinal % 20) + ".0",
            "GITHUB",
            idPrefix + ":release:v1." + (ordinal % 20) + ".0"));
    events.add(
        event(
            today.minusDays(10),
            "COMMUNITY",
            "EXTERNAL_PR_MERGED",
            "External pull request merged",
            "Improve " + spec.name() + " docs",
            html + "/pull/" + (10 + ordinal),
            "GITHUB",
            idPrefix + ":pr-merged"));
    events.add(
        event(
            today.minusDays(7),
            "MILESTONE",
            "STAR_MILESTONE",
            "Reached " + nearestStarThreshold(spec.stars()) + " stars",
            null,
            html,
            "SYSTEM",
            idPrefix + ":stars:" + nearestStarThreshold(spec.stars())));
    events.add(
        event(
            today.minusDays(5),
            "PROMOTION",
            "DEVTO_ARTICLE",
            "Dev.to: Introducing " + spec.name(),
            "Walkthrough of " + spec.name() + " for operators",
            "https://dev.to/" + spec.ownerLogin() + "/" + spec.name(),
            "MANUAL",
            idPrefix + ":devto"));
    events.add(
        event(
            today.minusDays(2),
            "PROMOTION",
            "REDDIT_POST",
            "Reddit: " + spec.name() + " deep dive",
            "Community discussion for " + spec.name(),
            "https://reddit.com/r/programming/comments/" + spec.ownerLogin() + "-" + spec.name(),
            "MANUAL",
            idPrefix + ":reddit"));
    if (ordinal % 2 == 0) {
      events.add(
          event(
              today.minusDays(1),
              "PROMOTION",
              "HACKER_NEWS_POST",
              "HN: " + spec.name(),
              null,
              "https://news.ycombinator.com/item?id=" + spec.ownerLogin() + spec.githubId(),
              "MANUAL",
              idPrefix + ":hn"));
    }
    return List.copyOf(events);
  }

  public List<String> referrers() {
    return REFERRERS;
  }

  public List<NorthstarRepoSpec> northstarRepos() {
    return NORTHSTAR_REPOS;
  }

  /** Matches WireMock northstar view scale: base grows by repo ordinal and day. */
  public static int viewsFor(int repoOrdinal, int dayIndex) {
    return 40 + repoOrdinal * 19 + dayIndex * 3;
  }

  public static int clonesFor(int repoOrdinal, int dayIndex) {
    return 2 + repoOrdinal + (dayIndex % 5);
  }

  /** Aligns with WireMock northstar-referrers.json base counts, nudged by day. */
  public static int referrerViews(int repoOrdinal, int dayIndex, int referrerIndex) {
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

  public static int referrerUniques(int repoOrdinal, int dayIndex, int referrerIndex) {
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

  /** Aligns with WireMock northstar-paths.json base counts, nudged by day. */
  public static int pathViews(int repoOrdinal, int dayIndex, int pathIndex) {
    int base =
        switch (pathIndex) {
          case 0 -> 50 + repoOrdinal * 4;
          case 1 -> 18 + repoOrdinal;
          case 2 -> 7 + repoOrdinal;
          default -> 3;
        };
    return Math.max(1, base + dayIndex / 4);
  }

  public static int pathUniques(int repoOrdinal, int dayIndex, int pathIndex) {
    int base =
        switch (pathIndex) {
          case 0 -> 22 + repoOrdinal;
          case 1 -> 10;
          case 2 -> 5;
          default -> 2;
        };
    return Math.max(1, Math.min(pathViews(repoOrdinal, dayIndex, pathIndex), base + dayIndex / 6));
  }

  /** Rank improves over the 30d window and stays inside the default Top-50 limit. */
  public static int rankFor(int repoOrdinal, int dayIndex, int seriesOffset) {
    return Math.min(50, Math.max(1, 35 - dayIndex + (repoOrdinal % 6) + seriesOffset * 2));
  }

  public static int nearestStarThreshold(int stars) {
    if (stars >= 100) {
      return 100;
    }
    if (stars >= 50) {
      return 50;
    }
    return 10;
  }

  /** Deterministic public directory login: {@code atlas-01} … {@code atlas-30}. */
  public static String directoryOwnerLogin(int index) {
    return "atlas-%02d".formatted(index + 1);
  }

  public static List<String> directoryTopics(int ownerIndex, int repoIndex) {
    List<String> bundle =
        DIRECTORY_TOPIC_BUNDLES.get((ownerIndex + repoIndex) % DIRECTORY_TOPIC_BUNDLES.size());
    return List.copyOf(bundle);
  }

  /**
   * Owner-directory Contributors stays "—" unless every published repo of the owner has complete
   * login collection. Seed ~30% of atlas owners (and northstar) so those cards show 1..20.
   */
  public static boolean seedContributorsForOwner(String ownerLogin) {
    if (OWNER_LOGIN.equals(ownerLogin) || LONG_LOGIN_OWNER.equals(ownerLogin)) {
      return true;
    }
    if (ownerLogin != null && ownerLogin.startsWith("atlas-")) {
      int n = Integer.parseInt(ownerLogin.substring("atlas-".length()));
      return n % 3 == 1;
    }
    return false;
  }

  /** Exactly 100-char deterministic repo names for {@link #LONG_LOGIN_OWNER}. */
  public static String longLoginRepoName(int index) {
    char pad = (index % 2 == 0) ? 'x' : 'y';
    String prefix = "visual-truncation-repo-%02d-".formatted(index);
    return prefix + String.valueOf(pad).repeat(100 - prefix.length());
  }

  /** Deterministic contributor headcount in 1..20. */
  public static int contributorCount(long githubId) {
    return 1 + (int) (githubId % 20L);
  }

  private List<NorthstarRepoSpec> longLoginRepos() {
    List<NorthstarRepoSpec> repos = new ArrayList<>(LONG_LOGIN_REPO_COUNT);
    for (int index = 0; index < LONG_LOGIN_REPO_COUNT; index++) {
      String language = DIRECTORY_LANGUAGES.get(index % DIRECTORY_LANGUAGES.size());
      int stars = 500 - index * 17;
      repos.add(
          new NorthstarRepoSpec(
              LONG_LOGIN_REPO_GITHUB_ID_BASE + index,
              LONG_LOGIN_OWNER,
              longLoginRepoName(index),
              false,
              language,
              stars,
              20 + index,
              15 + index,
              index % 4,
              directoryTopics(index, 0)));
    }
    return List.copyOf(repos);
  }

  private List<NorthstarRepoSpec> lightweightRepos(
      String login, long repoGithubIdBase, String firstRepo, String secondRepo) {
    return List.of(
        new NorthstarRepoSpec(
            repoGithubIdBase, login, firstRepo, false, "Go", 42, 4, 3, 1, List.of("ops", "alerts")),
        new NorthstarRepoSpec(
            repoGithubIdBase + 1,
            login,
            secondRepo,
            false,
            "TypeScript",
            28,
            3,
            2,
            0,
            List.of("events", "queue")));
  }

  private List<NorthstarCatalogEntry> directoryEntries(int startingOrdinal) {
    List<NorthstarCatalogEntry> entries = new ArrayList<>();
    int ordinal = startingOrdinal;
    long nextRepoGithubId = DIRECTORY_REPO_GITHUB_ID_BASE;
    for (int index = 0; index < DIRECTORY_OWNER_COUNT; index++) {
      String login = directoryOwnerLogin(index);
      long ownerGithubId = DIRECTORY_OWNER_GITHUB_ID_BASE + index;
      int repoCount = index % 2 == 0 ? 2 : 1;
      for (int repoIndex = 0; repoIndex < repoCount; repoIndex++) {
        String repoName = repoIndex == 0 ? "core" : "tools";
        String language = DIRECTORY_LANGUAGES.get(index % DIRECTORY_LANGUAGES.size());
        int stars = 12 + index * 3 + repoIndex * 5;
        int watchers = 2 + index % 7;
        int forks = 1 + index % 5;
        NorthstarRepoSpec spec =
            new NorthstarRepoSpec(
                nextRepoGithubId++,
                login,
                repoName,
                false,
                language,
                stars,
                watchers,
                forks,
                index % 4,
                directoryTopics(index, repoIndex));
        entries.add(new NorthstarCatalogEntry(ownerGithubId, login, spec, ordinal++));
      }
    }
    return List.copyOf(entries);
  }

  private static NorthstarPathSnapshot pathRow(
      LocalDate date,
      Instant snapshotAt,
      String path,
      String title,
      int views,
      int uniques,
      boolean servicePath) {
    return new NorthstarPathSnapshot(date, snapshotAt, path, title, views, uniques, servicePath);
  }

  private static NorthstarGrowthEvent event(
      LocalDate day,
      String category,
      String type,
      String title,
      String description,
      String url,
      String source,
      String externalId) {
    Instant eventAt = day.atTime(LocalTime.of(15, 0)).toInstant(ZoneOffset.UTC);
    return new NorthstarGrowthEvent(
        eventAt, category, type, title, description, url, source, externalId);
  }

  private static NorthstarRepoSpec northstarRepo(
      long githubId,
      String name,
      boolean privateRepo,
      String language,
      int stars,
      int watchers,
      int forks,
      int openIssues,
      String topicA,
      String topicB,
      String topicC) {
    return new NorthstarRepoSpec(
        githubId,
        OWNER_LOGIN,
        name,
        privateRepo,
        language,
        stars,
        watchers,
        forks,
        openIssues,
        List.of(topicA, topicB, topicC));
  }
}
