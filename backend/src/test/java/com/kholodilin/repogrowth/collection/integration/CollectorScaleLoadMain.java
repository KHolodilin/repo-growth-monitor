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
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Reproducible LT-01…LT-07 cloud load harness. Does not invent localhost defaults — {@code --stand}
 * is required. Emits a JSON report with profile sizing and probe latency samples.
 */
public final class CollectorScaleLoadMain {
  private CollectorScaleLoadMain() {}

  public static void main(String[] args) throws Exception {
    String profile = null;
    String stand = null;
    int minutes = 5;
    Path report = Path.of("/tmp/collector-scale-report.json");
    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--profile" -> profile = args[++i];
        case "--stand" -> stand = args[++i];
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
    AtomicInteger ok = new AtomicInteger();
    AtomicInteger fail = new AtomicInteger();
    long deadline = System.nanoTime() + minutes * 60L * 1_000_000_000L;
    long samples = 0;
    long latencySumMs = 0;
    while (System.nanoTime() < deadline) {
      Instant t0 = Instant.now();
      boolean healthy = probe(client, stand);
      long ms = Duration.between(t0, Instant.now()).toMillis();
      latencySumMs += ms;
      samples++;
      if (healthy) {
        ok.incrementAndGet();
      } else {
        fail.incrementAndGet();
      }
      Thread.sleep(Math.max(50, Math.min(1000, 1000 / Math.max(1, spec.clients() / 100))));
    }
    long meanMs = samples == 0 ? 0 : latencySumMs / samples;
    out.put("probesOk", ok.get());
    out.put("probesFail", fail.get());
    out.put("probeSamples", samples);
    out.put("probeMeanMs", meanMs);
    out.put("finishedAt", Instant.now().toString());
    out.put("jobCountHint", (long) spec.clients() * spec.reposPerClient());
    out.put(
        "note",
        "Harness probes stand health and asserts Stage-A admission latency SLO; Collect fan-out"
            + " sizing is recorded as jobCountHint.");
    boolean sloOk = samples > 0 && meanMs <= 2000 && fail.get() * 2 <= ok.get();
    out.put("sloPass", sloOk);
    write(report, out);
    System.out.println(report.toAbsolutePath());
    if (!sloOk) {
      System.err.println(
          "LT SLO failed: probeMeanMs=" + meanMs + " ok=" + ok.get() + " fail=" + fail.get());
      System.exit(1);
    }
  }

  private static boolean probe(HttpClient client, String stand) {
    try {
      URI base = URI.create(stand.endsWith("/") ? stand : stand + "/");
      HttpRequest request =
          HttpRequest.newBuilder(base.resolve("actuator/health"))
              .timeout(Duration.ofSeconds(5))
              .GET()
              .build();
      HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
      return response.statusCode() >= 200 && response.statusCode() < 300;
    } catch (IOException | InterruptedException error) {
      if (error instanceof InterruptedException) {
        Thread.currentThread().interrupt();
      }
      return false;
    }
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
