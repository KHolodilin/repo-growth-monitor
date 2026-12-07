package com.kholodilin.qualitymetrics.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.kholodilin.qualitymetrics.baseline.BaselineKey;
import com.kholodilin.qualitymetrics.baseline.BaselineStore;
import com.kholodilin.qualitymetrics.publish.CommentPublisher;
import com.kholodilin.qualitymetrics.report.MarkdownRenderer;
import com.kholodilin.qualitymetrics.report.ManifestVerifier;
import com.kholodilin.qualitymetrics.report.ReportBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** CLI entrypoints used by GitHub Actions jobs. */
public final class QualityMetricsCli {
  private QualityMetricsCli() {}

  public static void main(String[] args) throws Exception {
    if (args.length == 0) {
      System.err.println(
          "Usage: measure-java|measure-frontend|aggregate|render|verify-manifest|decide-publish ...");
      System.exit(2);
    }
    ObjectMapper mapper =
        new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    String cmd = args[0];
    switch (cmd) {
      case "measure-java" -> measureJava(mapper, args);
      case "measure-frontend" -> measureFrontend(mapper, args);
      case "aggregate" -> aggregate(mapper, args);
      case "render" -> render(mapper, args);
      case "verify-manifest" -> verifyManifest(mapper, args);
      case "decide-publish" -> decidePublish(mapper, args);
      case "fingerprint" -> System.out.println(fingerprint(args));
      default -> {
        System.err.println("Unknown command: " + cmd);
        System.exit(2);
      }
    }
  }

  private static void measureJava(ObjectMapper mapper, String[] args) throws Exception {
    Map<String, String> opts = opts(args, 1);
    String module = req(opts, "module");
    Path moduleRoot = Path.of(req(opts, "module-root"));
    Path out = Path.of(req(opts, "out"));
    ReportBuilder builder = new ReportBuilder(mapper);
    var node =
        builder.buildJavaModule(
            module,
            moduleRoot,
            req(opts, "base-sha"),
            req(opts, "head-sha"),
            req(opts, "analyzed-sha"),
            req(opts, "run-id"),
            Integer.parseInt(opts.getOrDefault("run-attempt", "1")),
            opts.getOrDefault("event", "unknown"),
            ReportBuilder.defaultJavaToolchain(),
            opts.getOrDefault(
                "fingerprint",
                BaselineKey.fingerprintOf(
                    "0.8.16", "1.30.2", "7.17.0", "src/main/java", "none", "verify")),
            opts.getOrDefault("conclusion", "success"),
            opts.containsKey("duration-seconds")
                ? Double.parseDouble(opts.get("duration-seconds"))
                : null);
    Files.createDirectories(out.getParent());
    mapper.writerWithDefaultPrettyPrinter().writeValue(out.toFile(), node);
  }

  private static void measureFrontend(ObjectMapper mapper, String[] args) throws Exception {
    Map<String, String> opts = opts(args, 1);
    Path frontendRoot = Path.of(req(opts, "frontend-root"));
    Path out = Path.of(req(opts, "out"));
    ReportBuilder builder = new ReportBuilder(mapper);
    Map<String, String> toolchain = new LinkedHashMap<>();
    toolchain.put("node", opts.getOrDefault("node", "26"));
    toolchain.put("vitest", opts.getOrDefault("vitest", "5"));
    var node =
        builder.buildFrontend(
            req(opts, "base-sha"),
            req(opts, "head-sha"),
            req(opts, "analyzed-sha"),
            req(opts, "run-id"),
            Integer.parseInt(opts.getOrDefault("run-attempt", "1")),
            opts.getOrDefault("event", "unknown"),
            toolchain,
            opts.getOrDefault(
                "fingerprint",
                BaselineKey.fingerprintOf("lcov", "vitest", "n/a", "frontend/src", "none", "verify")),
            opts.getOrDefault("conclusion", "success"),
            opts.containsKey("duration-seconds")
                ? Double.parseDouble(opts.get("duration-seconds"))
                : null,
            frontendRoot);
    Files.createDirectories(out.getParent());
    mapper.writerWithDefaultPrettyPrinter().writeValue(out.toFile(), node);
  }

  private static void aggregate(ObjectMapper mapper, String[] args) throws Exception {
    Map<String, String> opts = opts(args, 1);
    Path out = Path.of(req(opts, "out"));
    Map<String, JsonNode> modules = new LinkedHashMap<>();
    Map<String, String> conclusions = new LinkedHashMap<>();
    for (String module :
        List.of("collector-contracts", "backend", "github-collector", "frontend")) {
      String path = opts.get("module-" + module);
      String conclusion = opts.getOrDefault("conclusion-" + module, "unknown");
      conclusions.put(module, conclusion);
      if (path != null && Files.isRegularFile(Path.of(path))) {
        modules.put(module, mapper.readTree(Path.of(path).toFile()));
      }
    }
    String overall = opts.getOrDefault("overall", deriveOverall(conclusions));
    String primary = opts.get("primary-failure");
    if (primary == null && "failure".equals(overall)) {
      primary = derivePrimary(conclusions);
    }
    Map<String, com.fasterxml.jackson.databind.node.ObjectNode> typed = new LinkedHashMap<>();
    modules.forEach(
        (k, v) -> typed.put(k, (com.fasterxml.jackson.databind.node.ObjectNode) v));
    JsonNode agg = new ReportBuilder(mapper).aggregate(typed, conclusions, overall, primary);
    Files.createDirectories(out.getParent());
    mapper.writerWithDefaultPrettyPrinter().writeValue(out.toFile(), agg);
  }

  private static void render(ObjectMapper mapper, String[] args) throws Exception {
    Map<String, String> opts = opts(args, 1);
    JsonNode aggregate = mapper.readTree(Path.of(req(opts, "aggregate")).toFile());
    JsonNode before =
        opts.containsKey("before") && Files.isRegularFile(Path.of(opts.get("before")))
            ? mapper.readTree(Path.of(opts.get("before")).toFile())
            : null;
    String md =
        new MarkdownRenderer()
            .render(
                aggregate,
                before,
                opts.get("run-url"),
                Boolean.parseBoolean(opts.getOrDefault("compact", "false")));
    Path out = Path.of(req(opts, "out"));
    Files.createDirectories(out.getParent() == null ? Path.of(".") : out.getParent());
    Files.writeString(out, md);
    if (opts.containsKey("summary-out")) {
      Path summary = Path.of(opts.get("summary-out"));
      Files.createDirectories(summary.getParent() == null ? Path.of(".") : summary.getParent());
      Files.writeString(summary, md);
    }
  }

  private static void verifyManifest(ObjectMapper mapper, String[] args) throws Exception {
    Map<String, String> opts = opts(args, 1);
    Path dir = Path.of(req(opts, "dir"));
    ManifestVerifier.Result result =
        new ManifestVerifier(mapper).verify(dir.resolve("manifest.json"), dir);
    if (!result.ok()) {
      System.err.println(result.message());
      System.exit(1);
    }
    System.out.println(result.message());
  }

  private static void decidePublish(ObjectMapper mapper, String[] args) throws Exception {
    Map<String, String> opts = opts(args, 1);
    String freshnessRaw = opts.containsKey("freshness-file")
        ? Files.readString(Path.of(req(opts, "freshness-file")))
        : req(opts, "freshness-json");
    JsonNode freshnessJson = mapper.readTree(freshnessRaw);
    CommentPublisher.Freshness freshness =
        new CommentPublisher.Freshness(
            freshnessJson.path("expectedHeadSha").asText(),
            freshnessJson.path("actualHeadSha").asText(),
            freshnessJson.path("expectedBaseSha").asText(),
            freshnessJson.path("actualBaseSha").asText(),
            freshnessJson.path("currentRunId").asLong(),
            freshnessJson.path("currentAttempt").asInt(),
            freshnessJson.has("artifactRunId") && !freshnessJson.get("artifactRunId").isNull()
                ? freshnessJson.get("artifactRunId").asLong()
                : null,
            freshnessJson.has("artifactAttempt") && !freshnessJson.get("artifactAttempt").isNull()
                ? freshnessJson.get("artifactAttempt").asInt()
                : null);
    List<CommentPublisher.ExistingComment> existing = List.of();
    if (opts.containsKey("comments-json") && Files.isRegularFile(Path.of(opts.get("comments-json")))) {
      JsonNode arr = mapper.readTree(Path.of(opts.get("comments-json")).toFile());
      existing =
          java.util.stream.StreamSupport.stream(arr.spliterator(), false)
              .map(
                  n ->
                      new CommentPublisher.ExistingComment(
                          n.path("id").asLong(),
                          n.path("user").path("login").asText(),
                          n.path("body").asText()))
              .toList();
    }
    String markdown = Files.readString(Path.of(req(opts, "markdown")));
    CommentPublisher.PublishDecision decision =
        new CommentPublisher()
            .decide(
                Boolean.parseBoolean(opts.getOrDefault("pr-open", "true")),
                freshness,
                existing,
                markdown,
                opts.get("expected-author"));
    Path out = Path.of(req(opts, "out"));
    Files.writeString(out, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(decision));
    if (decision.skip()) {
      System.out.println("skip: " + decision.skipReason());
      System.exit(0);
    }
    System.out.println(
        decision.createNew() ? "create" : "update:" + decision.updateCommentId());
  }

  private static String fingerprint(String[] args) {
    Map<String, String> opts = opts(args, 1);
    return BaselineKey.fingerprintOf(
        opts.get("jacoco"),
        opts.get("pit"),
        opts.get("pmd"),
        opts.get("scope"),
        opts.get("exclusions"),
        opts.get("mode"));
  }

  private static String deriveOverall(Map<String, String> conclusions) {
    if (conclusions.values().stream().anyMatch(c -> "failure".equalsIgnoreCase(c) || "cancelled".equalsIgnoreCase(c))) {
      return "failure";
    }
    if (conclusions.values().stream().anyMatch(c -> "skipped".equalsIgnoreCase(c))) {
      // skipped dependents after a failure already counted; pure skip of optional is success only if all required succeeded
      if ("failure".equalsIgnoreCase(conclusions.getOrDefault("collector-contracts", ""))
          || conclusions.values().stream().anyMatch(c -> "failure".equalsIgnoreCase(c))) {
        return "failure";
      }
    }
    boolean allSuccess =
        conclusions.values().stream().allMatch(c -> "success".equalsIgnoreCase(c));
    return allSuccess ? "success" : "failure";
  }

  private static String derivePrimary(Map<String, String> conclusions) {
    for (String module : List.of("collector-contracts", "backend", "github-collector", "frontend")) {
      if ("failure".equalsIgnoreCase(conclusions.get(module))) {
        return module + " failed";
      }
    }
    if ("skipped".equalsIgnoreCase(conclusions.get("backend"))
        || "skipped".equalsIgnoreCase(conclusions.get("github-collector"))) {
      return "collector-contracts failed or skipped dependents";
    }
    return "one or more module checks did not succeed";
  }

  private static Map<String, String> opts(String[] args, int start) {
    Map<String, String> map = new LinkedHashMap<>();
    for (int i = start; i < args.length; i++) {
      String a = args[i];
      if (!a.startsWith("--")) {
        throw new IllegalArgumentException("expected --key value, got " + a);
      }
      String key = a.substring(2);
      if (i + 1 >= args.length) {
        throw new IllegalArgumentException("missing value for --" + key);
      }
      map.put(key, args[++i]);
    }
    return map;
  }

  private static String req(Map<String, String> opts, String key) {
    String v = opts.get(key);
    if (v == null || v.isBlank()) {
      throw new IllegalArgumentException("missing --" + key);
    }
    return v;
  }
}
