package com.kholodilin.qualitymetrics.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kholodilin.qualitymetrics.jacoco.JacocoParser;
import com.kholodilin.qualitymetrics.lcov.LcovParser;
import com.kholodilin.qualitymetrics.model.CoverageCounters;
import com.kholodilin.qualitymetrics.model.MetricStatus;
import com.kholodilin.qualitymetrics.pit.PitParser;
import com.kholodilin.qualitymetrics.pmd.PmdMetricsAdapter;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Builds versioned module quality JSON from fresh verify artifacts. */
public final class ReportBuilder {
  public static final String SCHEMA_VERSION = "1";

  private final ObjectMapper mapper;
  private final JacocoParser jacocoParser = new JacocoParser();
  private final LcovParser lcovParser = new LcovParser();
  private final PitParser pitParser = new PitParser();
  private final PmdMetricsAdapter pmdAdapter = new PmdMetricsAdapter();

  public ReportBuilder(ObjectMapper mapper) {
    this.mapper = Objects.requireNonNull(mapper);
  }

  public ObjectNode buildJavaModule(
      String module,
      Path moduleRoot,
      String baseSha,
      String headSha,
      String analyzedSha,
      String workflowRunId,
      int runAttempt,
      String event,
      Map<String, String> toolchain,
      String fingerprint,
      String jobConclusion,
      Double durationSeconds) {
    ObjectNode root = base(module, baseSha, headSha, analyzedSha, workflowRunId, runAttempt, event, toolchain, fingerprint);
    boolean skipped = "skipped".equalsIgnoreCase(jobConclusion);
    boolean failed = "failure".equalsIgnoreCase(jobConclusion) || "cancelled".equalsIgnoreCase(jobConclusion);
    root.put("jobConclusion", jobConclusion == null ? "unknown" : jobConclusion);
    if (durationSeconds != null && Double.isFinite(durationSeconds)) {
      root.put("durationSeconds", durationSeconds);
    }

    ObjectNode metrics = mapper.createObjectNode();
    ObjectNode sources = mapper.createObjectNode();
    if (skipped) {
      root.put("executionStatus", MetricStatus.NOT_RUN.wire());
      putCoverage(metrics, "jacocoLine", CoverageCounters.notRun("module job skipped"));
      putCoverage(metrics, "jacocoBranch", CoverageCounters.notRun("module job skipped"));
      putPitSkipped(metrics, "module job skipped");
      metrics.putObject("complexity").put("status", MetricStatus.NOT_RUN.wire()).put("reason", "module job skipped");
      root.set("metrics", metrics);
      root.set("sourceReports", sources);
      return root;
    }

    Path jacocoXml = moduleRoot.resolve("target/site/jacoco/jacoco.xml");
    Path pitXml = moduleRoot.resolve("target/pit-reports/mutations.xml");
    Path srcMain = moduleRoot.resolve("src/main/java");
    sources.put("jacocoXml", jacocoXml.toString());
    sources.put("mutationsXml", pitXml.toString());
    sources.put("srcMainJava", srcMain.toString());

    JacocoParser.JacocoBundle jacoco = jacocoParser.parse(jacocoXml);
    putCoverage(metrics, "jacocoLine", jacoco.line());
    putCoverage(metrics, "jacocoBranch", jacoco.branch());

    PitParser.PitReport pit = pitParser.parse(pitXml);
    ObjectNode pitNode = metrics.putObject("pit");
    pitNode.put("status", pit.status().wire());
    if (pit.reason() != null) {
      pitNode.put("reason", pit.reason());
    }
    pitNode.put("total", pit.total());
    pitNode.put("detected", pit.detected());
    if (pit.rawScorePercent() != null) {
      pitNode.put("rawScorePercent", pit.rawScorePercent());
    } else {
      pitNode.putNull("rawScorePercent");
    }
    if (pit.nativeScorePercent() != null) {
      pitNode.put("nativeScorePercent", pit.nativeScorePercent());
    } else {
      pitNode.putNull("nativeScorePercent");
    }
    pitNode.put("analysisComplete", pit.analysisComplete());
    ObjectNode dist = pitNode.putObject("distribution");
    pit.distribution().forEach((k, v) -> dist.put(k.name().toLowerCase(), v));

    PmdMetricsAdapter.ModuleMetrics pmd = pmdAdapter.analyze(srcMain);
    ObjectNode complexity = metrics.putObject("complexity");
    complexity.put("status", pmd.status().wire());
    if (pmd.reason() != null) {
      complexity.put("reason", pmd.reason());
    }
    complexity.put("files", pmd.files());
    complexity.put("types", pmd.types());
    complexity.put("methods", pmd.methods());
    complexity.put("constructors", pmd.constructors());
    putNullableInt(complexity, "maxCyclomatic", pmd.maxCyclo());
    putNullableInt(complexity, "maxCognitive", pmd.maxCognitive());
    putNullableInt(complexity, "maxWmc", pmd.maxWmc());
    putNullableInt(complexity, "ncss", pmd.ncss());
    ArrayNode unsupported = complexity.putArray("unsupported");
    pmd.unsupported().forEach(unsupported::add);

    MetricStatus exec =
        failed || jacoco.line().status() == MetricStatus.ERROR || pit.status() == MetricStatus.ERROR
            ? MetricStatus.ERROR
            : MetricStatus.MEASURED;
    if (failed) {
      root.put("executionStatus", MetricStatus.ERROR.wire());
      root.put("primaryFailure", "module job conclusion=" + jobConclusion);
    } else {
      root.put("executionStatus", exec.wire());
    }
    root.set("metrics", metrics);
    root.set("sourceReports", sources);
    root.put("generatedAt", Instant.now().toString());
    return root;
  }

  public ObjectNode buildFrontend(
      String baseSha,
      String headSha,
      String analyzedSha,
      String workflowRunId,
      int runAttempt,
      String event,
      Map<String, String> toolchain,
      String fingerprint,
      String jobConclusion,
      Double durationSeconds,
      Path frontendRoot) {
    ObjectNode root =
        base(
            "frontend",
            baseSha,
            headSha,
            analyzedSha,
            workflowRunId,
            runAttempt,
            event,
            toolchain,
            fingerprint);
    root.put("jobConclusion", jobConclusion == null ? "unknown" : jobConclusion);
    if (durationSeconds != null && Double.isFinite(durationSeconds)) {
      root.put("durationSeconds", durationSeconds);
    }
    ObjectNode metrics = mapper.createObjectNode();
    ObjectNode sources = mapper.createObjectNode();
    if ("skipped".equalsIgnoreCase(jobConclusion)) {
      root.put("executionStatus", MetricStatus.NOT_RUN.wire());
      putCoverage(metrics, "lcovLine", CoverageCounters.notRun("frontend job skipped"));
      putCoverage(metrics, "lcovBranch", CoverageCounters.notRun("frontend job skipped"));
      metrics
          .putObject("pit")
          .put("status", MetricStatus.UNSUPPORTED.wire())
          .put("reason", "not applicable to frontend");
      metrics
          .putObject("complexity")
          .put("status", MetricStatus.UNSUPPORTED.wire())
          .put("reason", "Java PMD metrics not applicable to frontend");
      root.set("metrics", metrics);
      root.set("sourceReports", sources);
      return root;
    }
    Path lcov = frontendRoot.resolve("coverage/lcov.info");
    sources.put("lcovInfo", lcov.toString());
    LcovParser.LcovBundle bundle = lcovParser.parse(lcov);
    putCoverage(metrics, "lcovLine", bundle.line());
    putCoverage(metrics, "lcovBranch", bundle.branch());
    metrics
        .putObject("pit")
        .put("status", MetricStatus.UNSUPPORTED.wire())
        .put("reason", "not applicable to frontend");
    metrics
        .putObject("complexity")
        .put("status", MetricStatus.UNSUPPORTED.wire())
        .put("reason", "Java PMD metrics not applicable to frontend");
    boolean failed = "failure".equalsIgnoreCase(jobConclusion);
    root.put(
        "executionStatus",
        failed || bundle.line().status() == MetricStatus.ERROR
            ? MetricStatus.ERROR.wire()
            : MetricStatus.MEASURED.wire());
    if (failed) {
      root.put("primaryFailure", "frontend job conclusion=" + jobConclusion);
    }
    root.set("metrics", metrics);
    root.set("sourceReports", sources);
    root.put("generatedAt", Instant.now().toString());
    return root;
  }

  public ObjectNode aggregate(
      Map<String, ObjectNode> modules,
      Map<String, String> conclusions,
      String overallStatus,
      String primaryFailure) {
    ObjectNode agg = mapper.createObjectNode();
    agg.put("schemaVersion", SCHEMA_VERSION);
    agg.put("kind", "aggregate");
    agg.put("overallStatus", overallStatus);
    if (primaryFailure != null) {
      agg.put("primaryFailure", primaryFailure);
    }
    ObjectNode moduleStatuses = agg.putObject("moduleStatuses");
    conclusions.forEach(moduleStatuses::put);
    ObjectNode moduleReports = agg.putObject("modules");
    modules.forEach(moduleReports::set);
    agg.put("generatedAt", Instant.now().toString());
    return agg;
  }

  private ObjectNode base(
      String module,
      String baseSha,
      String headSha,
      String analyzedSha,
      String workflowRunId,
      int runAttempt,
      String event,
      Map<String, String> toolchain,
      String fingerprint) {
    ObjectNode root = mapper.createObjectNode();
    root.put("schemaVersion", SCHEMA_VERSION);
    root.put("module", module);
    root.put("baseSha", baseSha);
    root.put("headSha", headSha);
    root.put("analyzedSha", analyzedSha);
    root.put("workflowRunId", workflowRunId);
    root.put("runAttempt", runAttempt);
    root.put("event", event);
    ObjectNode tool = root.putObject("toolchain");
    (toolchain == null ? Map.<String, String>of() : toolchain).forEach(tool::put);
    root.put("measurementFingerprint", fingerprint);
    return root;
  }

  private void putCoverage(ObjectNode metrics, String name, CoverageCounters counters) {
    ObjectNode node = metrics.putObject(name);
    node.put("status", counters.status().wire());
    if (counters.reason() != null) {
      node.put("reason", counters.reason());
    }
    node.put("covered", counters.covered());
    node.put("missed", counters.missed());
    Double pct = counters.percent();
    if (pct == null) {
      node.putNull("percent");
    } else {
      node.put("percent", pct);
    }
  }

  private void putPitSkipped(ObjectNode metrics, String reason) {
    ObjectNode pit = metrics.putObject("pit");
    pit.put("status", MetricStatus.NOT_RUN.wire());
    pit.put("reason", reason);
    pit.put("total", 0);
    pit.put("detected", 0);
    pit.putNull("rawScorePercent");
    pit.putNull("nativeScorePercent");
    pit.put("analysisComplete", false);
    pit.putObject("distribution");
  }

  private static void putNullableInt(ObjectNode node, String field, Integer value) {
    if (value == null) {
      node.putNull(field);
    } else {
      node.put(field, value);
    }
  }

  public static Map<String, String> defaultJavaToolchain() {
    Map<String, String> map = new LinkedHashMap<>();
    map.put("jacoco", "0.8.16");
    map.put("pitest", "1.30.2");
    map.put("pmd", "7.17.0");
    map.put("dependencyCheck", "12.1.9");
    return map;
  }
}
