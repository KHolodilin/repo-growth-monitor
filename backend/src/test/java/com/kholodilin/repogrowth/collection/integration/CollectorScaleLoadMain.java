package com.kholodilin.repogrowth.collection.integration;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Reproducible LT-01…LT-07 cloud load harness. Requires {@code --stand}. Probes readiness, then
 * drives real Collect HTTP when {@code --token} and {@code --repo-ids} are provided. Health-only
 * runs never set {@code sloPass=true} (TZ §13.2 / §13.4).
 */
public final class CollectorScaleLoadMain {
  private CollectorScaleLoadMain() {}

  public static void main(String[] args) throws Exception {
    System.exit(run(args));
  }

  /** Testable entry that never calls {@link System#exit}. Returns process exit code. */
  public static int run(String[] args) throws Exception {
    String profile = null;
    String stand = null;
    String token = null;
    String cookie = null;
    String csrf = null;
    String repoIds = null;
    int minutes = 5;
    Path report = Path.of("/tmp/collector-scale-report.json");
    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--profile" -> profile = args[++i];
        case "--stand" -> stand = args[++i];
        case "--token" -> token = args[++i];
        case "--cookie" -> cookie = args[++i];
        case "--csrf" -> csrf = args[++i];
        case "--repo-ids" -> repoIds = args[++i];
        case "--minutes" -> minutes = Integer.parseInt(args[++i]);
        case "--report" -> report = Path.of(args[++i]);
        default -> throw new IllegalArgumentException("Unknown arg " + args[i]);
      }
    }
    if (profile == null || stand == null || stand.isBlank()) {
      throw new IllegalArgumentException("--profile and --stand are required");
    }
    ProfileSpec spec = ProfileSpec.of(profile);
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("profile", profile);
    out.put("stand", stand);
    out.put("clients", spec.clients());
    out.put("reposPerClientHint", spec.reposPerClient());
    out.put("startedAt", Instant.now().toString());
    out.put("minutes", minutes);
    out.put(
        "slo",
        Map.of(
            "admissionP95Ms", 2000,
            "dispatchP95Ms", 5000,
            "applyP95Ms", 3000,
            "recoveryP95Ms", 30_000,
            "heapMbMax", 2048));

    HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    if (!probe(client, stand)) {
      out.put("sloPass", false);
      out.put("error", "stand health probe failed");
      write(report, out);
      System.err.println("Stand unhealthy: " + stand);
      return 1;
    }

    List<Long> repos = parseRepoIds(repoIds);
    boolean collectMode =
        !repos.isEmpty()
            && ((token != null && !token.isBlank()) || (cookie != null && !cookie.isBlank()));
    out.put("collectMode", collectMode);
    out.put("repoIds", repos);
    out.put("authMode", cookie != null && !cookie.isBlank() ? "cookie" : "bearer");
    out.put("jobCountHint", (long) spec.clients() * spec.reposPerClient());

    AtomicInteger ok = new AtomicInteger();
    AtomicInteger fail = new AtomicInteger();
    List<Long> admissionSamples = new ArrayList<>();
    List<Long> dispatchSamples = new ArrayList<>();
    List<Long> applySamples = new ArrayList<>();
    long deadline = System.nanoTime() + minutes * 60L * 1_000_000_000L;
    if (collectMode) {
      int idx = 0;
      while (System.nanoTime() < deadline) {
        long repoId = repos.get(idx % repos.size());
        idx++;
        Instant t0 = Instant.now();
        boolean accepted = collect(client, stand, token, cookie, csrf, repoId);
        long ms = Duration.between(t0, Instant.now()).toMillis();
        admissionSamples.add(ms);
        if (accepted) {
          ok.incrementAndGet();
          Instant visible = waitUntilActive(client, stand, token, cookie, csrf, repoId, 5_000);
          if (visible != null) {
            dispatchSamples.add(Duration.between(t0, visible).toMillis());
          }
          Instant settled = waitUntilSettled(client, stand, token, cookie, csrf, repoId, 15_000);
          if (settled != null) {
            applySamples.add(Duration.between(t0, settled).toMillis());
          }
        } else {
          fail.incrementAndGet();
        }
        Thread.sleep(Math.max(50, Math.min(1000, 1000 / Math.max(1, spec.clients() / 100))));
      }
    } else {
      out.put(
          "note",
          "Health readiness only — pass --token/--cookie and --repo-ids to drive real Collect. "
              + "sloPass stays false without Collect samples (TZ §13.4).");
      while (System.nanoTime() < deadline) {
        Instant t0 = Instant.now();
        boolean healthy = probe(client, stand);
        admissionSamples.add(Duration.between(t0, Instant.now()).toMillis());
        if (healthy) {
          ok.incrementAndGet();
        } else {
          fail.incrementAndGet();
        }
        Thread.sleep(250);
      }
    }

    long p95 = percentile(admissionSamples, 0.95);
    long dispatchP95 = percentile(dispatchSamples, 0.95);
    long applyP95 = percentile(applySamples, 0.95);
    out.put("probesOk", ok.get());
    out.put("probesFail", fail.get());
    out.put("admissionSamples", admissionSamples.size());
    out.put("admissionP95Ms", p95);
    out.put("dispatchSamples", dispatchSamples.size());
    out.put("dispatchP95Ms", dispatchP95);
    out.put("applySamples", applySamples.size());
    out.put("applyP95Ms", applyP95);
    out.put("finishedAt", Instant.now().toString());
    boolean sloOk =
        evaluateSlo(
            profile,
            collectMode,
            ok.get(),
            fail.get(),
            admissionSamples,
            dispatchSamples,
            applySamples,
            List.of());
    out.put("sloPass", sloOk);
    write(report, out);
    System.out.println(report.toAbsolutePath());
    if (!sloOk) {
      System.err.println(
          "LT SLO failed: collectMode="
              + collectMode
              + " admissionP95Ms="
              + p95
              + " ok="
              + ok.get()
              + " fail="
              + fail.get());
      return 1;
    }
    return 0;
  }

  private static List<Long> parseRepoIds(String raw) {
    List<Long> ids = new ArrayList<>();
    if (raw == null || raw.isBlank()) {
      return ids;
    }
    for (String part : raw.split(",")) {
      String trimmed = part.trim();
      if (!trimmed.isEmpty()) {
        ids.add(Long.parseLong(trimmed));
      }
    }
    return ids;
  }

  private static Instant waitUntilActive(
      HttpClient client,
      String stand,
      String token,
      String cookie,
      String csrf,
      long repoId,
      long timeoutMs)
      throws InterruptedException {
    long end = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < end) {
      String body = collectionStatus(client, stand, token, cookie, csrf);
      String slice = repositorySlice(body, repoId);
      if (slice != null
          && (slice.contains("\"RUNNING\"")
              || slice.contains("\"WAITING\"")
              || slice.contains("\"PLANNED\""))) {
        return Instant.now();
      }
      Thread.sleep(100);
    }
    return null;
  }

  private static Instant waitUntilSettled(
      HttpClient client,
      String stand,
      String token,
      String cookie,
      String csrf,
      long repoId,
      long timeoutMs)
      throws InterruptedException {
    long end = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < end) {
      String body = collectionStatus(client, stand, token, cookie, csrf);
      String slice = repositorySlice(body, repoId);
      if (slice != null && (slice.contains("\"FAILED\"") || slice.contains("\"CANCELLED\""))) {
        return null;
      }
      if (slice != null && (slice.contains("\"SUCCESS\"") || slice.contains("\"PARTIAL\""))) {
        return Instant.now();
      }
      Thread.sleep(200);
    }
    return null;
  }

  /** The status object for one repository, so another row cannot settle this one. */
  private static String repositorySlice(String body, long repoId) {
    if (body == null) {
      return null;
    }
    String marker = "\"id\":" + repoId;
    int at = body.indexOf(marker);
    if (at < 0) {
      return null;
    }
    int next = body.indexOf("\"id\":", at + marker.length());
    return next < 0 ? body.substring(at) : body.substring(at, next);
  }

  private static String collectionStatus(
      HttpClient client, String stand, String token, String cookie, String csrf) {
    try {
      URI base = URI.create(stand.endsWith("/") ? stand : stand + "/");
      HttpRequest.Builder builder =
          HttpRequest.newBuilder(base.resolve("api/v1/collection-status"))
              .timeout(Duration.ofSeconds(5))
              .GET();
      if (cookie != null && !cookie.isBlank()) {
        builder.header("Cookie", cookie);
        if (csrf != null && !csrf.isBlank()) {
          builder.header("X-XSRF-TOKEN", csrf);
        }
      } else if (token != null && !token.isBlank()) {
        builder.header("Authorization", "Bearer " + token);
      }
      HttpResponse<String> response =
          client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() >= 200 && response.statusCode() < 300) {
        return response.body();
      }
      return null;
    } catch (IOException | InterruptedException error) {
      if (error instanceof InterruptedException) {
        Thread.currentThread().interrupt();
      }
      return null;
    }
  }

  private static boolean collect(
      HttpClient client, String stand, String token, String cookie, String csrf, long repoId) {
    try {
      URI base = URI.create(stand.endsWith("/") ? stand : stand + "/");
      HttpRequest.Builder builder =
          HttpRequest.newBuilder(base.resolve("api/v1/repositories/" + repoId + "/collections"))
              .timeout(Duration.ofSeconds(15))
              .header("Idempotency-Key", UUID.randomUUID().toString())
              .header("Content-Type", "application/json");
      if (cookie != null && !cookie.isBlank()) {
        builder.header("Cookie", cookie);
        if (csrf != null && !csrf.isBlank()) {
          builder.header("X-XSRF-TOKEN", csrf);
        }
      } else if (token != null && !token.isBlank()) {
        builder.header("Authorization", "Bearer " + token);
      }
      HttpRequest request = builder.POST(HttpRequest.BodyPublishers.ofString("{}")).build();
      HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
      return response.statusCode() >= 200 && response.statusCode() < 300;
    } catch (IOException | InterruptedException error) {
      if (error instanceof InterruptedException) {
        Thread.currentThread().interrupt();
      }
      return false;
    }
  }

  private static boolean probe(HttpClient client, String stand) {
    try {
      URI base = URI.create(stand.endsWith("/") ? stand : stand + "/");
      for (String path : List.of("actuator/health", "login")) {
        HttpRequest request =
            HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(5)).GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 200 && response.statusCode() < 400) {
          return true;
        }
      }
      return false;
    } catch (IOException | InterruptedException error) {
      if (error instanceof InterruptedException) {
        Thread.currentThread().interrupt();
      }
      return false;
    }
  }

  /**
   * Health probes and empty dispatch, apply, or recovery samples cannot pass (TZ §13.4). LT-06
   * requires recovered attempts. This entry point does not create §13.3 populations; the cluster
   * runner does.
   */
  static boolean evaluateSlo(
      String profile,
      boolean collectMode,
      int ok,
      int fail,
      List<Long> admission,
      List<Long> dispatch,
      List<Long> apply,
      List<Long> recovery) {
    if (!collectMode || ok < 1 || fail != 0 || admission.isEmpty()) {
      return false;
    }
    if (percentile(admission, 0.95) > 2000) {
      return false;
    }
    if (dispatch.isEmpty() || percentile(dispatch, 0.95) > 5000) {
      return false;
    }
    if (apply.isEmpty() || percentile(apply, 0.95) > 3000) {
      return false;
    }
    boolean recoveryRequired = "LT-06".equals(profile) || "BURST-FAULT".equals(profile);
    if (!recoveryRequired) {
      return true;
    }
    return !recovery.isEmpty() && percentile(recovery, 0.95) <= 30_000;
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

  private static void write(Path report, Map<String, Object> out) throws IOException {
    Files.createDirectories(report.toAbsolutePath().getParent());
    StringBuilder json = new StringBuilder();
    json.append("{\n");
    boolean first = true;
    for (Map.Entry<String, Object> entry : out.entrySet()) {
      if (!first) {
        json.append(",\n");
      }
      first = false;
      json.append("  ")
          .append(quote(entry.getKey()))
          .append(": ")
          .append(jsonValue(entry.getValue()));
    }
    json.append("\n}\n");
    Files.writeString(report, json.toString());
  }

  private static String jsonValue(Object value) {
    if (value == null) {
      return "null";
    }
    if (value instanceof Boolean || value instanceof Number) {
      return value.toString();
    }
    if (value instanceof List<?> list) {
      StringBuilder nested = new StringBuilder("[");
      boolean first = true;
      for (Object item : list) {
        if (!first) {
          nested.append(", ");
        }
        first = false;
        nested.append(jsonValue(item));
      }
      return nested.append(']').toString();
    }
    if (value instanceof Map<?, ?> map) {
      StringBuilder nested = new StringBuilder("{");
      boolean first = true;
      for (Map.Entry<?, ?> entry : map.entrySet()) {
        if (!first) {
          nested.append(", ");
        }
        first = false;
        nested
            .append(quote(String.valueOf(entry.getKey())))
            .append(": ")
            .append(jsonValue(entry.getValue()));
      }
      return nested.append('}').toString();
    }
    return quote(String.valueOf(value));
  }

  private static String quote(String text) {
    return "\""
        + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")
        + "\"";
  }

  record ProfileSpec(int clients, int reposPerClient) {
    static ProfileSpec of(String profile) {
      String key = profile.trim().toUpperCase(Locale.ROOT);
      return switch (key) {
        case "LT-01", "1000X1" -> new ProfileSpec(1000, 1);
        case "LT-02", "1X1000" -> new ProfileSpec(1, 1000);
        case "LT-03", "UNEVEN-10K" -> new ProfileSpec(1000, 10);
        case "LT-04", "SEARCH-TOPIC" -> new ProfileSpec(100, 20);
        case "LT-05", "IDENTITIES" -> new ProfileSpec(50, 20);
        case "LT-06", "BURST-FAULT" -> new ProfileSpec(200, 5);
        case "LT-07", "SOAK" -> new ProfileSpec(100, 5);
        default -> throw new IllegalArgumentException("Unknown profile " + profile);
      };
    }
  }
}
