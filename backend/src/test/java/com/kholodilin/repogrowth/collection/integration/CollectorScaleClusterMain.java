package com.kholodilin.repogrowth.collection.integration;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Seeds distinguishable clients and drives real Collect against a two-backend, three-collector
 * stand. {@code sloPass} stays false without the population, samples, and, for LT-06, recoveries.
 */
public final class CollectorScaleClusterMain {
  private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
  private static final SecureRandom RANDOM = new SecureRandom();

  private CollectorScaleClusterMain() {}

  public static void main(String[] args) throws Exception {
    System.exit(run(args));
  }

  static int run(String[] args) throws Exception {
    Map<String, String> opt = options(args);
    String phase = required(opt, "phase");
    try (Connection connection =
        DriverManager.getConnection(
            required(opt, "jdbc"), required(opt, "db-user"), required(opt, "db-password"))) {
      connection.setAutoCommit(false);
      return switch (phase) {
        case "seed" -> {
          seed(connection);
          connection.commit();
          yield 0;
        }
        case "bind" -> {
          bind(connection);
          connection.commit();
          yield 0;
        }
        case "run" -> runScenarios(connection, opt);
        case "score" -> {
          opt.put("score-only", "true");
          yield runScenarios(connection, opt);
        }
        default -> throw new IllegalArgumentException("Unknown phase " + phase);
      };
    }
  }

  private static int runScenarios(Connection connection, Map<String, String> opt) throws Exception {
    String raw = required(opt, "scenario");
    List<String> names =
        "all".equals(raw)
            ? List.of(
                "A03", "A04", "A05", "LT-01", "LT-02", "LT-03", "LT-03U", "LT-04", "LT-05", "LT-06",
                "LT-07")
            : List.of(raw.split(","));
    Path dir = Path.of(opt.getOrDefault("report-dir", "/tmp/rgm-lt/reports"));
    Files.createDirectories(dir);
    int failed = 0;
    for (String name : names) {
      String scenario = name.trim();
      if (scenario.isEmpty()) {
        continue;
      }
      Map<String, Object> report = execute(connection, scenario, opt);
      Path file = dir.resolve(scenario.toLowerCase(Locale.ROOT) + ".json");
      Files.writeString(file, json(report));
      System.out.println(file.toAbsolutePath());
      if (!Boolean.TRUE.equals(report.get("sloPass"))) {
        failed++;
      }
    }
    return failed == 0 ? 0 : 1;
  }

  private static Map<String, Object> execute(
      Connection connection, String scenario, Map<String, String> opt) throws Exception {
    Instant started = Instant.now();
    List<Path> logs = logs(opt);
    Map<Path, Long> offsets = logOffsets(logs);
    String code = code(scenario);
    control(opt, "ok");
    if ("A03".equals(scenario)) {
      control(opt, "reset-a03");
      clearA03Budget(connection);
    }
    int searchBaseline =
        opt.containsKey("search-baseline")
            ? Integer.parseInt(opt.get("search-baseline"))
            : stats(opt).search;
    List<Repo> repos = repos(connection, code);
    if (opt.containsKey("score-only")) {
      Map<String, Object> scored = new LinkedHashMap<>();
      scored.put("scenario", scenario);
      scored.put("fixture", code);
      scored.put("clients", distinctUsers(repos));
      scored.put("repos", repos.size());
      scored.put("backends", 2);
      scored.put("collectors", 3);
      scored.put("scoredAt", Instant.now().toString());
      fillOutcome(connection, code, logs, offsets, scored, scenario);
      if ("A05".equals(scenario)) {
        scored.put("searchHttp", number(scored.get("httpSearch")) - searchBaseline);
      }
      scored.put("sloPass", passes(scenario, scored));
      return scored;
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("scenario", scenario);
    out.put("fixture", code);
    out.put("clients", distinctUsers(repos));
    out.put("repos", repos.size());
    out.put("startedAt", started.toString());
    out.put("backends", 2);
    out.put("collectors", 3);
    if ("LT-07".equals(scenario)) {
      soak(connection, code, opt, repos, out);
      waitTerminal(connection, code, false, Duration.ofMinutes(40));
    } else if ("A04".equals(scenario)) {
      collectAll(opt, List.of(repos.getFirst()));
      awaitSearch(opt, 1, Duration.ofMinutes(3));
      control(opt, "ban-search");
      control(opt, "arm");
      int coreAtBan = stats(opt).core;
      int refusedBefore = stats(opt).searchRefused;
      collectAll(opt, List.of(repos.get(1)));
      long banWindow = System.nanoTime() + Duration.ofMinutes(3).toNanos();
      while (System.nanoTime() < banWindow && stats(opt).searchRefused <= refusedBefore) {
        Thread.sleep(1_000);
      }
      JournalStats after = stats(opt);
      out.put("searchBanViolations", after.searchBanViolations);
      out.put("coreDuringBan", after.core - coreAtBan);
      out.put("admissionSamples", repos.size());
      out.put("admissionP95Ms", 0);
      control(opt, "ok");
      waitTerminal(connection, code, true, Duration.ofMinutes(15));
    } else if ("A03".equals(scenario)) {
      List<Long> admission = collectAll(opt, repos);
      out.put("admissionSamples", admission.size());
      out.put("admissionP95Ms", percentile(admission, 0.95));
      long deadline = System.nanoTime() + Duration.ofMinutes(5).toNanos();
      while (System.nanoTime() < deadline && !stats(opt).a03Announced) {
        Thread.sleep(1_000);
      }
      // Permits already in flight still reach the journal after the first 403. Arm only once
      // the core counter has been quiet, then require 20s with the shared budget holding the ban.
      int seenCore = stats(opt).core;
      int stable = 0;
      long drainDeadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
      while (System.nanoTime() < drainDeadline && stable < 5) {
        Thread.sleep(1_000);
        int nowCore = stats(opt).core;
        if (nowCore == seenCore) {
          stable++;
        } else {
          seenCore = nowCore;
          stable = 0;
        }
      }
      out.put("a03CoreStable", stable >= 5);
      if (stable >= 5) {
        control(opt, "arm");
        Thread.sleep(20_000);
        control(opt, "reset-a03");
        long resume = System.nanoTime() + Duration.ofMinutes(4).toNanos();
        while (System.nanoTime() < resume && stats(opt).a03Resumed < 1) {
          Thread.sleep(1_000);
        }
      }
    } else if ("LT-04".equals(scenario)) {
      int searchBefore = stats(opt).search;
      // Ban before admission so search calls observe the block instead of finishing first.
      control(opt, "ban-search");
      List<Long> admission = collectAll(opt, repos);
      out.put("admissionSamples", admission.size());
      out.put("admissionP95Ms", percentile(admission, 0.95));
      awaitSearch(opt, searchBefore + 1, Duration.ofMinutes(5));
      int seenSearch = stats(opt).search;
      int stable = 0;
      long drainDeadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
      while (System.nanoTime() < drainDeadline && stable < 3) {
        Thread.sleep(1_000);
        int nowSearch = stats(opt).search;
        if (nowSearch == seenSearch) {
          stable++;
        } else {
          seenSearch = nowSearch;
          stable = 0;
        }
      }
      control(opt, "arm");
      int coreAtBan = stats(opt).core;
      Thread.sleep(15_000);
      JournalStats during = stats(opt);
      out.put("searchBanViolations", during.searchBanViolations);
      out.put("coreDuringBan", during.core - coreAtBan);
      out.put("searchAtUnban", during.search);
      control(opt, "ok");
      waitTerminal(connection, code, true, Duration.ofMinutes(timeoutMinutes(scenario)));
    } else if ("LT-06".equals(scenario)) {
      int partialBase = stats(opt).partialGraphql;
      int rotatedBase = stats(opt).rotatedSeen;
      int faultBase = stats(opt).faultsServed;
      int retryBase =
          countText(Path.of("/tmp/rgm-lt/logs/collector-c.log"), "Delivery retry scheduled");
      List<Long> admission = collectAll(opt, repos);
      out.put("admissionSamples", admission.size());
      out.put("admissionP95Ms", percentile(admission, 0.95));
      control(opt, "fault");
      control(opt, "partial-graphql");
      rotateLt06(connection);
      out.put("killedAt", Instant.now().toString());
      bounceBackend(opt);
      restartCollector(opt);
      waitTerminal(connection, code, false, Duration.ofMinutes(timeoutMinutes(scenario)));
      JournalStats after = stats(opt);
      out.put("partialGraphql", after.partialGraphql - partialBase);
      out.put("rotatedSeen", after.rotatedSeen - rotatedBase);
      out.put("faultsServed", after.faultsServed - faultBase);
      out.put(
          "deliveryRetries",
          countText(Path.of("/tmp/rgm-lt/logs/collector-c.log"), "Delivery retry scheduled")
              - retryBase);
    } else {
      List<Long> admission = collectAll(opt, repos);
      out.put("admissionSamples", admission.size());
      out.put("admissionP95Ms", percentile(admission, 0.95));
      waitTerminal(connection, code, false, Duration.ofMinutes(timeoutMinutes(scenario)));
    }
    fillOutcome(connection, code, logs, offsets, out, scenario);
    if ("A05".equals(scenario)) {
      out.put("searchHttp", number(out.get("httpSearch")) - searchBaseline);
    }
    profileExtras(connection, code, out);
    out.put("finishedAt", Instant.now().toString());
    out.put("sloPass", passes(scenario, out));
    return out;
  }

  private static void soak(
      Connection connection,
      String code,
      Map<String, String> opt,
      List<Repo> repos,
      Map<String, Object> out)
      throws Exception {
    Instant start = Instant.now();
    Instant deadline = start.plus(Duration.ofMinutes(60));
    int waves = 0;
    int rejectedWaves = 0;
    int peakHeap = 0;
    List<Long> admission = new ArrayList<>();
    while (Instant.now().isBefore(deadline)) {
      if (waves % 4 == 3) {
        control(opt, "fault");
      } else {
        control(opt, "ok");
      }
      // Keep the collectors busy for the whole hour without enqueueing a fresh 3k tasks
      // every five seconds. A full queue is already the load.
      if (openTasks(connection, code, false) < 1_500) {
        try {
          admission.addAll(collectAll(opt, repos));
        } catch (Exception ex) {
          rejectedWaves++;
          System.out.println("lt07 collect wave failed: " + ex.getClass().getSimpleName());
        }
      }
      int reading = heap(System.getenv("LT_METRICS"));
      if (reading < 0) {
        peakHeap = -1;
      } else if (peakHeap >= 0) {
        peakHeap = Math.max(peakHeap, reading);
      }
      waves++;
      long elapsed = Duration.between(start, Instant.now()).toMinutes();
      System.out.println("lt07 soak minute=" + elapsed + " waves=" + waves);
      Thread.sleep(5_000);
    }
    control(opt, "ok");
    out.put("soakMinutes", Duration.between(start, Instant.now()).toMinutes());
    out.put("soakWaves", waves);
    out.put("rejectedWaves", rejectedWaves);
    out.put("peakHeapMiB", peakHeap);
    out.put("admissionSamples", admission.size());
    out.put("admissionP95Ms", percentile(admission, 0.95));
  }

  private static void clearA03Budget(Connection connection) throws Exception {
    try (Statement statement = connection.createStatement()) {
      statement.execute(
          """
          UPDATE github_budget
             SET remaining = 500000,
                 cooldown_until = NULL,
                 next_request_at = clock_timestamp(),
                 reset_at = clock_timestamp() + interval '1 hour'
           WHERE identity_key = 'github:user:a03-shared'
          """);
    }
    connection.commit();
  }

  private static void fillOutcome(
      Connection connection,
      String code,
      List<Path> logs,
      Map<Path, Long> offsets,
      Map<String, Object> out,
      String scenario)
      throws Exception {
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            SELECT count(*) AS total,
                   count(*) FILTER (WHERE t.state = 'SUCCEEDED') AS ok,
                   count(*) FILTER (WHERE t.state IN ('FAILED','RESULT_UNAVAILABLE')) AS bad,
                   count(*) FILTER (WHERE t.state = 'CANCELLED') AS cancelled,
                   count(*) FILTER (
                     WHERE t.state NOT IN ('SUCCEEDED','FAILED','RESULT_UNAVAILABLE','CANCELLED')
                   ) AS open
            FROM collection_task t
            JOIN lt_fixture f ON f.repository_id = t.repository_id
            WHERE f.scenario = ?
              AND t.created_at >= ?::timestamptz
            """)) {
      ps.setString(1, code);
      ps.setString(2, since(out));
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        out.put("tasks", rs.getInt("total"));
        out.put("succeeded", rs.getInt("ok"));
        out.put("failed", rs.getInt("bad"));
        out.put("cancelled", rs.getInt("cancelled"));
        out.put("open", rs.getInt("open"));
      }
    }
    try (PreparedStatement types =
        connection.prepareStatement(
            """
            SELECT t.task_type,
                   count(*) FILTER (WHERE t.state = 'SUCCEEDED') AS ok,
                   count(*) FILTER (WHERE t.state IN ('FAILED','RESULT_UNAVAILABLE')) AS bad
            FROM collection_task t
            JOIN lt_fixture f ON f.repository_id = t.repository_id
            WHERE f.scenario = ?
              AND t.created_at >= ?::timestamptz
            GROUP BY t.task_type
            """)) {
      types.setString(1, code);
      types.setString(2, since(out));
      try (ResultSet rs = types.executeQuery()) {
        while (rs.next()) {
          String type = rs.getString("task_type");
          if ("SEARCH_QUERY".equals(type)) {
            out.put("searchSucceeded", rs.getInt("ok"));
            out.put("searchFailed", rs.getInt("bad"));
          }
          if ("TOPIC_WATCH".equals(type)) {
            out.put("topicSucceeded", rs.getInt("ok"));
            out.put("topicFailed", rs.getInt("bad"));
          }
        }
      }
    }
    out.put("crossedOwners", crossed(connection, code));
    out.put("nodes", nodes(connection, code));
    out.put("runNodes", nodesSince(connection, code, out.get("startedAt")));
    List<Long> dispatch = logDurations(logs, offsets, "Dispatch start", "Dispatch accepted");
    List<Long> apply = logDurations(logs, offsets, "apply start", "apply done");
    List<Long> recovery = recoverySamples(connection, code, out.get("killedAt"), since(out));
    out.put("dispatchSamples", dispatch.size());
    out.put("dispatchP95Ms", percentile(dispatch, 0.95));
    out.put("applySamples", apply.size());
    out.put("applyP95Ms", percentile(apply, 0.95));
    out.put("recoverySamples", recovery.size());
    out.put("recoveryP95Ms", percentile(recovery, 0.95));
    out.put("recoveryUnacked", recoveryUnacked(connection, code, out.get("killedAt"), since(out)));
    out.put("backendADispatches", countLog(logs, 0, offsets, "Dispatch accepted"));
    out.put(
        "backendBDispatches",
        logs.size() < 2 ? 0 : countLog(logs, 1, offsets, "Dispatch accepted"));
    JournalStats stats = stats(optQuiet(out, scenario));
    out.put("httpCore", stats.core);
    out.put("httpSearch", stats.search);
    out.put("httpGraphql", stats.graphql);
    out.put("searchRefused", stats.searchRefused);
    out.put("searchResumed", stats.searchResumed);
    out.put("a03Refused", stats.a03Refused);
    out.put("a03Resumed", stats.a03Resumed);
    out.put("heapMiB", heap(System.getenv("LT_METRICS")));
    if ("A03".equals(scenario)) {
      out.put("a03Announced", stats.a03Announced);
      out.put("a03Violations", stats.a03Violations);
    }
    if ("A05".equals(scenario)) {
      out.put("searchHttp", stats.search);
    }
  }

  private static Map<String, String> optQuiet(Map<String, Object> ignored, String scenario) {
    Map<String, String> opt = new LinkedHashMap<>();
    opt.put("journal", System.getenv().getOrDefault("LT_JOURNAL", "http://127.0.0.1:8090"));
    opt.put("scenario", scenario);
    return opt;
  }

  private static boolean passes(String scenario, Map<String, Object> out) {
    int clients = number(out.get("clients"));
    int repos = number(out.get("repos"));
    if (!population(scenario, clients, repos)) {
      return false;
    }
    if (number(out.get("crossedOwners")) != 0 || number(out.get("nodes")) < 1) {
      return false;
    }
    if (number(out.get("heapMiB")) <= 0 || number(out.get("heapMiB")) > 2048) {
      return false;
    }
    if (number(out.get("cancelled")) != 0) {
      return false;
    }
    if ("A03".equals(scenario)) {
      return Boolean.TRUE.equals(out.get("a03Announced"))
          && Boolean.TRUE.equals(out.get("a03CoreStable"))
          && number(out.get("a03Violations")) == 0
          && number(out.get("a03Refused")) > 0
          && number(out.get("a03Resumed")) > 0
          && number(out.get("runNodes")) >= 3
          && number(out.get("backendADispatches")) > 0
          && number(out.get("backendBDispatches")) > 0
          && number(out.get("succeeded")) > 0;
    }
    if ("A04".equals(scenario)) {
      return number(out.get("searchBanViolations")) == 0
          && number(out.get("searchRefused")) > 0
          && number(out.get("searchResumed")) > 0
          && number(out.get("coreDuringBan")) > 0
          && number(out.get("succeeded")) > 0;
    }
    if ("A05".equals(scenario)) {
      return number(out.get("searchHttp")) == 229
          && number(out.get("runNodes")) >= 3
          && number(out.get("searchSucceeded")) == 30
          && number(out.get("topicSucceeded")) == 256
          && number(out.get("searchFailed")) == 0
          && number(out.get("topicFailed")) == 0;
    }
    if (number(out.get("admissionSamples")) < 1 || number(out.get("admissionP95Ms")) > 2000) {
      return false;
    }
    if (number(out.get("dispatchSamples")) < 1 || number(out.get("dispatchP95Ms")) > 5000) {
      return false;
    }
    if (number(out.get("applySamples")) < 1 || number(out.get("applyP95Ms")) > 3000) {
      return false;
    }
    if (number(out.get("failed")) != 0 || number(out.get("open")) != 0) {
      return false;
    }
    if ("LT-02".equals(scenario)) {
      return number(out.get("runNodes")) >= 3
          && number(out.get("noiseTouched")) == 5
          && number(out.get("noiseFirstMs")) >= 0;
    }
    if ("LT-04".equals(scenario)) {
      return number(out.get("runNodes")) >= 3
          && number(out.get("searchBanViolations")) == 0
          && number(out.get("searchRefused")) > 0
          && number(out.get("searchResumed")) > 0
          && number(out.get("coreDuringBan")) > 0;
    }
    if ("LT-05".equals(scenario)) {
      return number(out.get("runNodes")) >= 3
          && number(out.get("sharedBudgets")) >= 4
          && number(out.get("budgetRowsPerIdentity")) <= 3;
    }
    if ("LT-06".equals(scenario)) {
      return number(out.get("runNodes")) >= 3
          && number(out.get("recoverySamples")) > 0
          && number(out.get("recoveryP95Ms")) <= 30_000
          && number(out.get("recoveryUnacked")) == 0
          && number(out.get("faultsServed")) > 0
          && number(out.get("partialGraphql")) > 0
          && number(out.get("rotatedSeen")) > 0
          && number(out.get("deliveryRetries")) > 0;
    }
    if ("LT-07".equals(scenario)) {
      return number(out.get("soakMinutes")) >= 60
          && number(out.get("rejectedWaves")) == 0
          && number(out.get("peakHeapMiB")) > 0
          && number(out.get("peakHeapMiB")) <= 2048
          && number(out.get("runNodes")) >= 3
          && number(out.get("tasks")) > 0
          && number(out.get("succeeded")) == number(out.get("tasks"));
    }
    return number(out.get("tasks")) > 0
        && number(out.get("succeeded")) == number(out.get("tasks"))
        && number(out.get("tasks")) >= repos
        && number(out.get("runNodes")) >= 3;
  }

  private static boolean population(String scenario, int clients, int repos) {
    return switch (scenario) {
      case "A03" -> clients == 1 && repos == 15;
      case "A04" -> clients == 1 && repos == 2;
      case "A05" -> clients == 10 && repos == 10;
      case "LT-01" -> clients == 1000 && repos == 1000;
      case "LT-02" -> clients == 6 && repos == 1005;
      case "LT-03", "LT-03U" -> clients == 1000 && repos == 10_000;
      case "LT-04" -> clients == 100 && repos == 2000;
      case "LT-05" -> clients == 50 && repos == 1000;
      case "LT-06" -> clients == 200 && repos == 1000;
      case "LT-07" -> clients == 100 && repos == 500;
      default -> false;
    };
  }

  private static int timeoutMinutes(String scenario) {
    return switch (scenario) {
      case "LT-03", "LT-03U" -> 240;
      case "LT-01", "LT-02", "LT-04", "LT-06" -> 90;
      case "LT-07" -> 40;
      default -> 20;
    };
  }

  private static void waitTerminal(
      Connection connection, String code, boolean searchMayWait, Duration timeout)
      throws Exception {
    long end = System.nanoTime() + timeout.toNanos();
    while (System.nanoTime() < end) {
      int open = openTasks(connection, code, searchMayWait);
      System.out.println(code + " open=" + open);
      if (open == 0) {
        return;
      }
      Thread.sleep(5_000);
    }
  }

  private static int openTasks(Connection connection, String code, boolean searchMayWait)
      throws Exception {
    String sql =
        """
        SELECT count(*) FROM collection_task t
        JOIN lt_fixture f ON f.repository_id = t.repository_id
        WHERE f.scenario = ?
          AND t.state NOT IN ('SUCCEEDED','FAILED','RESULT_UNAVAILABLE','CANCELLED')
        """;
    if (searchMayWait) {
      sql += " AND t.task_type <> 'SEARCH_QUERY'";
    }
    try (PreparedStatement ps = connection.prepareStatement(sql)) {
      ps.setString(1, code);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        return rs.getInt(1);
      }
    }
  }

  private static List<Long> collectAll(Map<String, String> opt, List<Repo> repos) throws Exception {
    Map<String, List<Repo>> byUser = new LinkedHashMap<>();
    for (Repo repo : repos) {
      byUser.computeIfAbsent(repo.username, key -> new ArrayList<>()).add(repo);
    }
    ExecutorService pool = Executors.newFixedThreadPool(4);
    try {
      List<Future<List<Long>>> futures = new ArrayList<>();
      int index = 0;
      for (Map.Entry<String, List<Repo>> entry : byUser.entrySet()) {
        String base = index++ % 2 == 0 ? required(opt, "backend-a") : required(opt, "backend-b");
        futures.add(pool.submit(collectUser(base, entry.getKey(), entry.getValue())));
      }
      List<Long> samples = new ArrayList<>();
      for (Future<List<Long>> future : futures) {
        samples.addAll(future.get());
      }
      return samples;
    } finally {
      pool.shutdownNow();
    }
  }

  private static Callable<List<Long>> collectUser(String base, String username, List<Repo> repos) {
    return () -> {
      HttpClient client =
          HttpClient.newBuilder()
              .cookieHandler(new CookieManager())
              .followRedirects(HttpClient.Redirect.NEVER)
              .connectTimeout(Duration.ofSeconds(5))
              .build();
      login(client, base, username);
      List<Long> samples = new ArrayList<>();
      for (Repo repo : repos) {
        long t0 = System.nanoTime();
        HttpRequest request =
            HttpRequest.newBuilder(
                    URI.create(base + "/api/v1/repositories/" + repo.id + "/collections"))
                .timeout(Duration.ofSeconds(30))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", csrf(client, base))
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        samples.add(Duration.ofNanos(System.nanoTime() - t0).toMillis());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
          throw new IllegalStateException(
              "collect " + repo.id + " -> " + response.statusCode() + " " + response.body());
        }
      }
      return samples;
    };
  }

  private static void login(HttpClient client, String base, String username) throws Exception {
    csrf(client, base);
    String body =
        "username="
            + URLEncoder.encode(username, StandardCharsets.UTF_8)
            + "&password="
            + URLEncoder.encode(username, StandardCharsets.UTF_8);
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(base + "/login"))
            .timeout(Duration.ofSeconds(60))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("X-XSRF-TOKEN", csrf(client, base))
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
    String location = response.headers().firstValue("location").orElse("");
    if (response.statusCode() >= 400 || location.contains("error")) {
      throw new IllegalStateException(
          "login failed for " + username + " status " + response.statusCode() + " at " + location);
    }
  }

  private static String csrf(HttpClient client, String base) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(base + "/login"))
            .timeout(Duration.ofSeconds(60))
            .GET()
            .build();
    client.send(request, HttpResponse.BodyHandlers.discarding());
    CookieManager cookies = (CookieManager) client.cookieHandler().orElseThrow();
    return cookies.getCookieStore().get(URI.create(base + "/")).stream()
        .filter(cookie -> "XSRF-TOKEN".equals(cookie.getName()))
        .map(cookie -> cookie.getValue())
        .findFirst()
        .orElse("");
  }

  private static void seed(Connection connection) throws Exception {
    try (Statement statement = connection.createStatement()) {
      statement.execute(
          """
          CREATE TABLE IF NOT EXISTS demo_mock_login (
            username text PRIMARY KEY,
            password text NOT NULL,
            display_name text NOT NULL,
            enabled boolean NOT NULL DEFAULT TRUE,
            github_id bigint NOT NULL,
            github_login text NOT NULL,
            legacy_issuer text,
            legacy_subject text,
            sync_on_boot boolean NOT NULL DEFAULT TRUE
          )
          """);
      statement.execute(
          """
          CREATE TABLE IF NOT EXISTS lt_fixture (
            scenario text NOT NULL,
            username text NOT NULL,
            repository_id bigint NOT NULL,
            github_id bigint NOT NULL
          )
          """);
      statement.execute("TRUNCATE lt_fixture");
    }
    long next = 7_300_000_000_000L;
    next = seedEven(connection, "a03", 1, 15, next);
    next = seedEven(connection, "a04", 1, 2, next);
    seedPinned(connection);
    next = seedEven(connection, "lt01", 1000, 1, next);
    next = seedLt02(connection, next);
    next = seedEven(connection, "lt03", 1000, 10, next);
    next = seedUneven(connection, next);
    next = seedEven(connection, "lt04", 100, 20, next);
    next = seedEven(connection, "lt05", 50, 20, next);
    next = seedEven(connection, "lt06", 200, 5, next);
    seedEven(connection, "lt07", 100, 5, next);
    seedA04Search(connection);
    seedA05Work(connection);
    seedLt04Search(connection);
    markPublic(connection, "a05");
    markPublic(connection, "lt05");
  }

  private static long seedEven(
      Connection connection, String scenario, int clients, int reposEach, long next)
      throws Exception {
    for (int client = 0; client < clients; client++) {
      next = insertClient(connection, scenario, client, reposEach, next);
    }
    return next;
  }

  private static long seedLt02(Connection connection, long next) throws Exception {
    next = insertClient(connection, "lt02", 0, 1000, next);
    for (int client = 1; client <= 5; client++) {
      next = insertClient(connection, "lt02", client, 1, next);
    }
    return next;
  }

  private static long seedUneven(Connection connection, long next) throws Exception {
    for (int client = 0; client < 1000; client++) {
      int repos = client == 0 ? 910 : client < 100 ? 10 : 9;
      next = insertClient(connection, "lt03u", client, repos, next);
    }
    return next;
  }

  private static long insertClient(
      Connection connection, String scenario, int client, int repos, long next) throws Exception {
    String username = scenario + "-" + String.format(Locale.ROOT, "%04d", client);
    long ownerGithub = next++;
    long ownerId;
    try (PreparedStatement ps =
        connection.prepareStatement(
            "INSERT INTO github_owner(github_id, login, owner_type) VALUES (?, ?, 'USER') RETURNING id")) {
      ps.setLong(1, ownerGithub);
      ps.setString(2, username);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        ownerId = rs.getLong(1);
      }
    }
    try (PreparedStatement login =
        connection.prepareStatement(
            """
            INSERT INTO demo_mock_login(
              username, password, display_name, enabled, github_id, github_login,
              legacy_issuer, legacy_subject, sync_on_boot)
            VALUES (?, ?, ?, TRUE, ?, ?, 'mock', ?, TRUE)
            """)) {
      login.setString(1, username);
      login.setString(2, username);
      login.setString(3, username);
      login.setLong(4, ownerGithub);
      login.setString(5, username);
      login.setString(6, username);
      login.executeUpdate();
    }
    try (PreparedStatement repo =
            connection.prepareStatement(
                """
                INSERT INTO repository(
                  github_id, owner_id, name, full_name, visibility, stars, watchers, forks,
                  tracking_enabled, account_accessible)
                VALUES (?, ?, ?, ?, 'PRIVATE', 1, 1, 0, TRUE, TRUE)
                RETURNING id
                """);
        PreparedStatement fixture =
            connection.prepareStatement(
                "INSERT INTO lt_fixture(scenario, username, repository_id, github_id) VALUES (?, ?, ?, ?)")) {
      for (int i = 0; i < repos; i++) {
        long githubId = next++;
        String name = "r" + githubId;
        repo.setLong(1, githubId);
        repo.setLong(2, ownerId);
        repo.setString(3, name);
        repo.setString(4, username + "/" + name);
        long repositoryId;
        try (ResultSet rs = repo.executeQuery()) {
          rs.next();
          repositoryId = rs.getLong(1);
        }
        fixture.setString(1, scenario);
        fixture.setString(2, username);
        fixture.setLong(3, repositoryId);
        fixture.setLong(4, githubId);
        fixture.executeUpdate();
      }
    }
    return next;
  }

  private static void seedPinned(Connection connection) throws Exception {
    List<Long> ids = new ArrayList<>();
    long cursor = 8_100_000_000_000L;
    while (ids.size() < 10) {
      int remainder = Math.floorMod(Long.toString(cursor).hashCode(), 3);
      if (remainder == ids.size() % 3) {
        ids.add(cursor);
      }
      cursor++;
    }
    int client = 0;
    for (Long githubId : ids) {
      String username = String.format(Locale.ROOT, "a05-%04d", client++);
      long ownerId;
      try (PreparedStatement ps =
          connection.prepareStatement(
              "INSERT INTO github_owner(github_id, login, owner_type) VALUES (?, ?, 'USER') RETURNING id")) {
        ps.setLong(1, githubId);
        ps.setString(2, username);
        try (ResultSet rs = ps.executeQuery()) {
          rs.next();
          ownerId = rs.getLong(1);
        }
      }
      try (PreparedStatement login =
          connection.prepareStatement(
              """
              INSERT INTO demo_mock_login(
                username, password, display_name, enabled, github_id, github_login,
                legacy_issuer, legacy_subject, sync_on_boot)
              VALUES (?, ?, ?, TRUE, ?, ?, 'mock', ?, TRUE)
              """)) {
        login.setString(1, username);
        login.setString(2, username);
        login.setString(3, username);
        login.setLong(4, githubId);
        login.setString(5, username);
        login.setString(6, username);
        login.executeUpdate();
      }
      long repositoryId;
      String name = "r" + githubId;
      try (PreparedStatement repo =
          connection.prepareStatement(
              """
              INSERT INTO repository(
                github_id, owner_id, name, full_name, visibility, stars, watchers, forks,
                tracking_enabled, account_accessible)
              VALUES (?, ?, ?, ?, 'PUBLIC', 1, 1, 0, TRUE, TRUE)
              RETURNING id
              """)) {
        repo.setLong(1, githubId);
        repo.setLong(2, ownerId);
        repo.setString(3, name);
        repo.setString(4, username + "/" + name);
        try (ResultSet rs = repo.executeQuery()) {
          rs.next();
          repositoryId = rs.getLong(1);
        }
      }
      try (PreparedStatement fixture =
          connection.prepareStatement(
              "INSERT INTO lt_fixture(scenario, username, repository_id, github_id) VALUES ('a05', ?, ?, ?)")) {
        fixture.setString(1, username);
        fixture.setLong(2, repositoryId);
        fixture.setLong(3, githubId);
        fixture.executeUpdate();
      }
    }
  }

  private static void markPublic(Connection connection, String scenario) throws Exception {
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            UPDATE repository r
               SET visibility = 'PUBLIC',
                   public_dashboard_enabled = TRUE,
                   public_search_enabled = TRUE,
                   public_topics_enabled = TRUE
              FROM lt_fixture f
             WHERE f.repository_id = r.id AND f.scenario = ?
            """)) {
      ps.setString(1, scenario);
      ps.executeUpdate();
    }
  }

  private static void seedA04Search(Connection connection) throws Exception {
    int n = 0;
    for (long repositoryId : repoIds(connection, "a04")) {
      try (PreparedStatement ps =
          connection.prepareStatement(
              "INSERT INTO search_query(repository_id, name, query, enabled, result_limit) VALUES (?, ?, 'a04-q', TRUE, 20)")) {
        ps.setLong(1, repositoryId);
        ps.setString(2, "a04-" + n++);
        ps.executeUpdate();
      }
    }
  }

  private static void seedA05Work(Connection connection) throws Exception {
    List<Long> ids = repoIds(connection, "a05");
    for (int i = 0; i < 20; i++) {
      insertSearch(connection, ids.get(i % ids.size()), "s-" + i, 20);
    }
    for (int i = 0; i < 10; i++) {
      insertSearch(connection, ids.get((i + 1) % ids.size()), "s-" + i, 20);
    }
    for (int i = 0; i < 209; i++) {
      insertTopic(connection, ids.get(i % ids.size()), "t-" + i);
    }
    for (int i = 0; i < 47; i++) {
      insertTopic(connection, ids.get((i + 1) % ids.size()), "t-" + i);
    }
    try (Statement statement = connection.createStatement()) {
      statement.execute(
          """
          INSERT INTO repository_topics(repository_id, topic)
          SELECT w.repository_id, w.topic
          FROM topic_watch w
          JOIN lt_fixture f ON f.repository_id = w.repository_id
          WHERE f.scenario = 'a05'
            AND NOT EXISTS (
              SELECT 1 FROM repository_topics existing
              WHERE existing.repository_id = w.repository_id AND existing.topic = w.topic
            )
          """);
    }
  }

  private static void seedLt04Search(Connection connection) throws Exception {
    List<Long> ids = repoIds(connection, "lt04");
    int limit = Math.min(40, ids.size());
    for (int i = 0; i < limit; i++) {
      insertSearch(connection, ids.get(i), "lt04-" + (i % 5), 20);
    }
  }

  private static void insertSearch(
      Connection connection, long repositoryId, String query, int limit) throws Exception {
    try (PreparedStatement ps =
        connection.prepareStatement(
            "INSERT INTO search_query(repository_id, name, query, enabled, result_limit) VALUES (?, ?, ?, TRUE, ?)")) {
      ps.setLong(1, repositoryId);
      ps.setString(2, query);
      ps.setString(3, query);
      ps.setInt(4, limit);
      ps.executeUpdate();
    }
  }

  private static void insertTopic(Connection connection, long repositoryId, String topic)
      throws Exception {
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            INSERT INTO topic_watch(repository_id, topic, sort, sort_order, enabled, result_limit)
            VALUES (?, ?, 'stars', 'desc', TRUE, 20)
            """)) {
      ps.setLong(1, repositoryId);
      ps.setString(2, topic);
      ps.executeUpdate();
    }
  }

  private static void bind(Connection connection) throws Exception {
    try (PreparedStatement ps =
            connection.prepareStatement(
                """
                SELECT f.scenario, f.username, f.repository_id, u.id AS user_id, o.id AS owner_id
                FROM lt_fixture f
                JOIN app_users u ON u.oidc_sub = f.username
                JOIN github_owner o ON o.login = f.username
                ORDER BY f.scenario, f.username, f.repository_id
                """);
        ResultSet rs = ps.executeQuery()) {
      String currentUser = "";
      long credentialId = -1;
      while (rs.next()) {
        String username = rs.getString("username");
        if (!username.equals(currentUser)) {
          currentUser = username;
          credentialId =
              insertCredential(
                  connection,
                  rs.getString("scenario"),
                  username,
                  rs.getLong("user_id"),
                  rs.getLong("owner_id"));
          try (PreparedStatement admin =
              connection.prepareStatement(
                  "INSERT INTO owner_admin(user_id, owner_id) VALUES (?, ?) ON CONFLICT DO NOTHING")) {
            admin.setLong(1, rs.getLong("user_id"));
            admin.setLong(2, rs.getLong("owner_id"));
            admin.executeUpdate();
          }
          try (PreparedStatement role =
              connection.prepareStatement(
                  "INSERT INTO user_roles(user_id, role) VALUES (?, 'ADMIN') ON CONFLICT (user_id, role) DO NOTHING")) {
            role.setLong(1, rs.getLong("user_id"));
            role.executeUpdate();
          }
        }
        try (PreparedStatement link =
            connection.prepareStatement(
                """
                INSERT INTO repository_credential(repository_id, credential_id, authorization_context)
                VALUES (?, ?, ?)
                ON CONFLICT (repository_id) DO NOTHING
                """)) {
          link.setLong(1, rs.getLong("repository_id"));
          link.setLong(2, credentialId);
          link.setObject(3, UUID.randomUUID());
          link.executeUpdate();
        }
      }
    }
  }

  private static long insertCredential(
      Connection connection, String scenario, String username, long userId, long ownerId)
      throws Exception {
    String ref = "lt-" + username;
    String token =
        "a03".equals(scenario)
            ? "a03-shared-token-0123456789abcdef"
            : "tok-" + username + "-0123456789abcdef";
    String identity = identityFor(scenario, username);
    byte[] nonce = new byte[12];
    RANDOM.nextBytes(nonce);
    byte[] cipher = encrypt(ref, 1, token, nonce);
    long credentialId;
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            INSERT INTO github_credential(
              ref, current_version, revoked, owner_id, name, user_id, quota_identity)
            VALUES (?, 1, FALSE, ?, ?, ?, ?)
            RETURNING id
            """)) {
      ps.setString(1, ref);
      ps.setLong(2, ownerId);
      ps.setString(3, username);
      ps.setLong(4, userId);
      ps.setString(5, identity);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        credentialId = rs.getLong(1);
      }
    }
    try (PreparedStatement version =
        connection.prepareStatement(
            """
            INSERT INTO github_credential_version(credential_id, version, key_id, nonce, ciphertext)
            VALUES (?, 1, 'mock', ?, ?)
            """)) {
      version.setLong(1, credentialId);
      version.setBytes(2, nonce);
      version.setBytes(3, cipher);
      version.executeUpdate();
    }
    return credentialId;
  }

  private static String identityFor(String scenario, String username) {
    if ("a03".equals(scenario)) {
      return "github:user:a03-shared";
    }
    if (!"lt05".equals(scenario)) {
      return "github:user:lt-" + username;
    }
    int index = Integer.parseInt(username.substring(username.length() - 4));
    return switch (index % 5) {
      case 1 -> "github:user:lt05-shared-pat";
      case 2 -> "github:installation:lt05-app";
      case 3 -> "github:bot:lt05";
      case 4 -> "github:anonymous:lt-nat";
      default -> "github:user:lt-" + username;
    };
  }

  private static byte[] encrypt(String ref, int version, String token, byte[] nonce)
      throws Exception {
    byte[] key = Base64.getDecoder().decode(KEY);
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(
        Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
    cipher.updateAAD(
        ("rgm-github:" + ref + ":" + version + ":mock").getBytes(StandardCharsets.UTF_8));
    return cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
  }

  private static List<Repo> repos(Connection connection, String code) throws Exception {
    List<Repo> repos = new ArrayList<>();
    try (PreparedStatement ps =
        connection.prepareStatement(
            "SELECT username, repository_id FROM lt_fixture WHERE scenario = ? ORDER BY username, repository_id")) {
      ps.setString(1, code);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          repos.add(new Repo(rs.getString(1), rs.getLong(2)));
        }
      }
    }
    return repos;
  }

  private static List<Long> repoIds(Connection connection, String code) throws Exception {
    List<Long> ids = new ArrayList<>();
    for (Repo repo : repos(connection, code)) {
      ids.add(repo.id);
    }
    return ids;
  }

  private static long firstRepo(Connection connection, String code) throws Exception {
    return repoIds(connection, code).getFirst();
  }

  private static int distinctUsers(List<Repo> repos) {
    return (int) repos.stream().map(repo -> repo.username).distinct().count();
  }

  private static int crossed(Connection connection, String code) throws Exception {
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            SELECT count(*) FROM repository r
            JOIN lt_fixture f ON f.repository_id = r.id
            JOIN github_owner o ON o.id = r.owner_id
            WHERE f.scenario = ? AND o.login <> f.username
            """)) {
      ps.setString(1, code);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        return rs.getInt(1);
      }
    }
  }

  private static int nodesSince(Connection connection, String code, Object startedAt)
      throws Exception {
    if (!(startedAt instanceof String started) || started.isBlank()) {
      return 0;
    }
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            SELECT count(DISTINCT n.node_key)
            FROM collection_attempt a
            JOIN collector_node n ON n.id = a.node_id
            JOIN collection_task t ON t.id = a.task_id
            JOIN lt_fixture f ON f.repository_id = t.repository_id
            WHERE f.scenario = ? AND a.assigned_at >= ?::timestamptz
            """)) {
      ps.setString(1, code);
      ps.setString(2, started);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        return rs.getInt(1);
      }
    }
  }

  private static int nodes(Connection connection, String code) throws Exception {
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            SELECT count(DISTINCT n.node_key)
            FROM collection_attempt a
            JOIN collector_node n ON n.id = a.node_id
            JOIN collection_task t ON t.id = a.task_id
            JOIN lt_fixture f ON f.repository_id = t.repository_id
            WHERE f.scenario = ?
            """)) {
      ps.setString(1, code);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        return rs.getInt(1);
      }
    }
  }

  private static String since(Map<String, Object> out) {
    Object started = out.get("startedAt");
    return started instanceof String stamp ? stamp : "1970-01-01T00:00:00Z";
  }

  private static List<Long> recoverySamples(
      Connection connection, String code, Object killedAt, String startedAt) throws Exception {
    List<Long> samples = new ArrayList<>();
    // Latency is the gap from the previous attempt's end to the replacement assignment.
    // killedAt only limits which replacements count, so queue time before the kill is not recovery.
    String window = killedAt == null ? startedAt : killedAt.toString();
    String sql =
        """
        SELECT EXTRACT(EPOCH FROM (a2.accepted_at - COALESCE(a1.completed_at, a1.assigned_at))) * 1000
        FROM collection_attempt a2
        JOIN collection_attempt a1 ON a1.task_id = a2.task_id AND a1.attempt_no = a2.attempt_no - 1
        JOIN collection_task t ON t.id = a2.task_id
        JOIN lt_fixture f ON f.repository_id = t.repository_id
        WHERE f.scenario = ? AND a2.attempt_no > 1 AND a2.accepted_at IS NOT NULL
          AND a2.assigned_at >= ?::timestamptz
        """;
    try (PreparedStatement ps = connection.prepareStatement(sql)) {
      ps.setString(1, code);
      ps.setString(2, window);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          samples.add(Math.max(0L, Math.round(rs.getDouble(1))));
        }
      }
    }
    return samples;
  }

  private static int recoveryUnacked(
      Connection connection, String code, Object killedAt, String startedAt) throws Exception {
    String window = killedAt == null ? startedAt : killedAt.toString();
    String sql =
        """
        SELECT count(*)
        FROM collection_attempt a2
        JOIN collection_task t ON t.id = a2.task_id
        JOIN lt_fixture f ON f.repository_id = t.repository_id
        WHERE f.scenario = ? AND a2.attempt_no > 1 AND a2.accepted_at IS NULL
          AND a2.assigned_at < now() - interval '30 seconds'
          AND a2.assigned_at >= ?::timestamptz
        """;
    try (PreparedStatement ps = connection.prepareStatement(sql)) {
      ps.setString(1, code);
      ps.setString(2, window);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        return rs.getInt(1);
      }
    }
  }

  private static void awaitSearch(Map<String, String> opt, int min, Duration timeout)
      throws Exception {
    long end = System.nanoTime() + timeout.toNanos();
    while (System.nanoTime() < end) {
      if (stats(opt).search >= min) {
        return;
      }
      Thread.sleep(1_000);
    }
  }

  private static void control(Map<String, String> opt, String mode) throws Exception {
    String journal =
        opt.getOrDefault(
            "journal", System.getenv().getOrDefault("LT_JOURNAL", "http://127.0.0.1:8090"));
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(journal + "/__control?mode=" + mode))
            .timeout(Duration.ofSeconds(5))
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();
    HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
  }

  private static JournalStats stats(Map<String, String> opt) throws Exception {
    String journal =
        opt.getOrDefault(
            "journal", System.getenv().getOrDefault("LT_JOURNAL", "http://127.0.0.1:8090"));
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(journal + "/__stats"))
            .timeout(Duration.ofSeconds(5))
            .GET()
            .build();
    String body =
        HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();
    JournalStats stats = new JournalStats();
    for (String line : body.split("\n")) {
      int eq = line.indexOf('=');
      if (eq < 0) {
        continue;
      }
      String key = line.substring(0, eq);
      String value = line.substring(eq + 1).trim();
      switch (key) {
        case "core" -> stats.core = Integer.parseInt(value);
        case "search" -> stats.search = Integer.parseInt(value);
        case "graphql" -> stats.graphql = Integer.parseInt(value);
        case "a03Announced" -> stats.a03Announced = Boolean.parseBoolean(value);
        case "a03Violations" -> stats.a03Violations = Integer.parseInt(value);
        case "a03Refused" -> stats.a03Refused = Integer.parseInt(value);
        case "a03Resumed" -> stats.a03Resumed = Integer.parseInt(value);
        case "searchBanViolations" -> stats.searchBanViolations = Integer.parseInt(value);
        case "searchRefused" -> stats.searchRefused = Integer.parseInt(value);
        case "searchResumed" -> stats.searchResumed = Integer.parseInt(value);
        case "partialGraphql" -> stats.partialGraphql = Integer.parseInt(value);
        case "rotatedSeen" -> stats.rotatedSeen = Integer.parseInt(value);
        case "faultsServed" -> stats.faultsServed = Integer.parseInt(value);
        default -> {
          /* ignore */
        }
      }
    }
    return stats;
  }

  private static void restartCollector(Map<String, String> opt) throws Exception {
    String script = opt.get("restart");
    if (script == null || script.isBlank()) {
      return;
    }
    Process process = new ProcessBuilder("bash", script).inheritIO().start();
    if (process.waitFor() != 0) {
      throw new IllegalStateException("collector restart failed");
    }
  }

  private static int heap(String metricsList) {
    if (metricsList == null || metricsList.isBlank()) {
      return -1;
    }
    int max = 0;
    for (String url : metricsList.split(",")) {
      try {
        HttpRequest request =
            HttpRequest.newBuilder(URI.create(url.trim()))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        String body =
            HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();
        int marker = body.indexOf("\"value\":");
        if (marker < 0) {
          return -1;
        }
        int start = marker + "\"value\":".length();
        int end = start;
        while (end < body.length()) {
          char ch = body.charAt(end);
          if ((ch >= '0' && ch <= '9')
              || ch == '.'
              || ch == 'e'
              || ch == 'E'
              || ch == '+'
              || ch == '-') {
            end++;
          } else {
            break;
          }
        }
        double bytes = Double.parseDouble(body.substring(start, end));
        max = Math.max(max, (int) Math.ceil(bytes / (1024 * 1024)));
      } catch (IOException | InterruptedException | NumberFormatException error) {
        if (error instanceof InterruptedException) {
          Thread.currentThread().interrupt();
        }
        return -1;
      }
    }
    return max;
  }

  private static List<Long> logDurations(
      List<Path> logs, Map<Path, Long> offsets, String start, String done) throws IOException {
    Map<String, Instant> opened = new LinkedHashMap<>();
    List<Long> samples = new ArrayList<>();
    for (Path log : logs) {
      if (!Files.exists(log)) {
        continue;
      }
      long offset = offsets.getOrDefault(log, 0L);
      for (String line : Files.readString(log).lines().skip(offset).toList()) {
        Instant stamp = stamp(line);
        String attempt = attempt(line);
        if (stamp == null || attempt == null) {
          continue;
        }
        if (line.contains(start)) {
          opened.put(attempt, stamp);
        } else if (line.contains(done)) {
          Instant began = opened.remove(attempt);
          if (began != null) {
            samples.add(Duration.between(began, stamp).toMillis());
          }
        }
      }
    }
    return samples;
  }

  private static int countLog(List<Path> logs, int index, Map<Path, Long> offsets, String text)
      throws IOException {
    if (index >= logs.size() || !Files.exists(logs.get(index))) {
      return 0;
    }
    Path log = logs.get(index);
    long offset = offsets.getOrDefault(log, 0L);
    int count = 0;
    for (String line : Files.readString(log).lines().skip(offset).toList()) {
      if (line.contains(text)) {
        count++;
      }
    }
    return count;
  }

  private static Instant stamp(String line) {
    int space = line.indexOf(' ');
    if (space < 0) {
      return null;
    }
    try {
      return Instant.parse(line.substring(0, space));
    } catch (RuntimeException error) {
      return null;
    }
  }

  private static String attempt(String line) {
    String marker = "attemptId=";
    int at = line.indexOf(marker);
    if (at < 0) {
      return null;
    }
    int start = at + marker.length();
    int end = start;
    while (end < line.length() && line.charAt(end) != ' ') {
      end++;
    }
    return line.substring(start, end);
  }

  private static Map<Path, Long> logOffsets(List<Path> logs) throws IOException {
    Map<Path, Long> offsets = new LinkedHashMap<>();
    for (Path log : logs) {
      offsets.put(log, Files.exists(log) ? Files.readAllLines(log).size() : 0L);
    }
    return offsets;
  }

  private static List<Path> logs(Map<String, String> opt) {
    String raw = opt.getOrDefault("logs", "");
    List<Path> logs = new ArrayList<>();
    if (raw.isBlank()) {
      return logs;
    }
    for (String part : raw.split(",")) {
      logs.add(Path.of(part.trim()));
    }
    return logs;
  }

  private static long percentile(List<Long> samples, double p) {
    if (samples.isEmpty()) {
      return 0;
    }
    List<Long> sorted = new ArrayList<>(samples);
    sorted.sort(Long::compareTo);
    int index = Math.min(sorted.size() - 1, (int) Math.ceil(p * sorted.size()) - 1);
    return sorted.get(Math.max(0, index));
  }

  private static int number(Object value) {
    if (value instanceof Number number) {
      return number.intValue();
    }
    if (value instanceof Boolean flag) {
      return flag ? 1 : 0;
    }
    return 0;
  }

  private static String code(String scenario) {
    return switch (scenario) {
      case "A03" -> "a03";
      case "A04" -> "a04";
      case "A05" -> "a05";
      case "LT-01" -> "lt01";
      case "LT-02" -> "lt02";
      case "LT-03" -> "lt03";
      case "LT-03U" -> "lt03u";
      case "LT-04" -> "lt04";
      case "LT-05" -> "lt05";
      case "LT-06" -> "lt06";
      case "LT-07" -> "lt07";
      default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
    };
  }

  private static Map<String, String> options(String[] args) {
    Map<String, String> opt = new LinkedHashMap<>();
    for (int i = 0; i < args.length; i++) {
      if (!args[i].startsWith("--")) {
        throw new IllegalArgumentException("Unknown arg " + args[i]);
      }
      opt.put(args[i].substring(2), args[++i]);
    }
    return opt;
  }

  private static String required(Map<String, String> opt, String key) {
    String value = opt.get(key);
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("--" + key + " is required");
    }
    return value;
  }

  private static String json(Map<String, Object> out) {
    StringBuilder builder = new StringBuilder("{\n");
    boolean first = true;
    for (Map.Entry<String, Object> entry : out.entrySet()) {
      if (!first) {
        builder.append(",\n");
      }
      first = false;
      builder
          .append("  \"")
          .append(entry.getKey())
          .append("\": ")
          .append(jsonValue(entry.getValue()));
    }
    return builder.append("\n}\n").toString();
  }

  private static String jsonValue(Object value) {
    if (value == null) {
      return "null";
    }
    if (value instanceof Boolean || value instanceof Number) {
      return value.toString();
    }
    return "\"" + String.valueOf(value).replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }

  private record Repo(String username, long id) {}

  private static void profileExtras(Connection connection, String code, Map<String, Object> out)
      throws Exception {
    if ("lt02".equals(code)) {
      noiseLatency(connection, out);
    }
    if ("lt05".equals(code)) {
      budgetShape(connection, out);
    }
  }

  private static void noiseLatency(Connection connection, Map<String, Object> out)
      throws Exception {
    Object started = out.get("startedAt");
    if (!(started instanceof String stamp)) {
      out.put("noiseTouched", 0);
      out.put("noiseFirstMs", -1);
      return;
    }
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            SELECT count(DISTINCT f.repository_id) AS touched,
                   EXTRACT(EPOCH FROM (min(a.assigned_at) - ?::timestamptz)) * 1000 AS first_ms
            FROM lt_fixture f
            JOIN collection_task t ON t.repository_id = f.repository_id
            JOIN collection_attempt a ON a.task_id = t.id
            WHERE f.scenario = 'lt02' AND f.username <> 'lt02-0000'
              AND a.assigned_at >= ?::timestamptz
            """)) {
      ps.setString(1, stamp);
      ps.setString(2, stamp);
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        out.put("noiseTouched", rs.getInt("touched"));
        out.put("noiseFirstMs", rs.getInt("first_ms"));
      }
    }
  }

  private static void budgetShape(Connection connection, Map<String, Object> out) throws Exception {
    try (PreparedStatement ps =
        connection.prepareStatement(
            """
            SELECT count(*) AS identities, COALESCE(max(rows_per), 0) AS max_rows
            FROM (
              SELECT identity_key, count(*) AS rows_per
              FROM github_budget
              WHERE identity_key IN (
                'github:user:lt05-shared-pat',
                'github:installation:lt05-app',
                'github:bot:lt05',
                'github:anonymous:lt-nat')
              GROUP BY identity_key
            ) grouped
            """)) {
      try (ResultSet rs = ps.executeQuery()) {
        rs.next();
        out.put("sharedBudgets", rs.getInt("identities"));
        out.put("budgetRowsPerIdentity", rs.getInt("max_rows"));
      }
    }
  }

  private static void rotateLt06(Connection connection) throws Exception {
    long credentialId;
    String ref;
    int version;
    try (PreparedStatement ps =
        connection.prepareStatement(
            "SELECT id, ref, current_version FROM github_credential WHERE name = 'lt06-0000'")) {
      try (ResultSet rs = ps.executeQuery()) {
        if (!rs.next()) {
          return;
        }
        credentialId = rs.getLong("id");
        ref = rs.getString("ref");
        version = rs.getInt("current_version") + 1;
      }
    }
    byte[] nonce = new byte[12];
    RANDOM.nextBytes(nonce);
    byte[] cipher = encrypt(ref, version, "tok-lt06-rot-0123456789abcdef", nonce);
    try (PreparedStatement insert =
        connection.prepareStatement(
            """
            INSERT INTO github_credential_version(credential_id, version, key_id, nonce, ciphertext)
            VALUES (?, ?, 'mock', ?, ?)
            """)) {
      insert.setLong(1, credentialId);
      insert.setInt(2, version);
      insert.setBytes(3, nonce);
      insert.setBytes(4, cipher);
      insert.executeUpdate();
    }
    try (PreparedStatement update =
        connection.prepareStatement(
            "UPDATE github_credential SET current_version = ? WHERE id = ?")) {
      update.setInt(1, version);
      update.setLong(2, credentialId);
      update.executeUpdate();
    }
    connection.commit();
  }

  private static void bounceBackend(Map<String, String> opt) throws Exception {
    String script = opt.get("bounce");
    if (script == null || script.isBlank()) {
      return;
    }
    Process process = new ProcessBuilder("bash", script).inheritIO().start();
    if (process.waitFor() != 0) {
      throw new IllegalStateException("backend bounce failed");
    }
  }

  private static int countText(Path file, String text) throws IOException {
    if (!Files.exists(file)) {
      return 0;
    }
    int count = 0;
    for (String line : Files.readAllLines(file)) {
      if (line.contains(text)) {
        count++;
      }
    }
    return count;
  }

  private static final class JournalStats {
    int core;
    int search;
    int graphql;
    boolean a03Announced;
    int a03Violations;
    int searchBanViolations;
    int a03Refused;
    int a03Resumed;
    int searchRefused;
    int searchResumed;
    int partialGraphql;
    int rotatedSeen;
    int faultsServed;
  }
}
