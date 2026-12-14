package com.kholodilin.qualitymetrics.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.kholodilin.qualitymetrics.publish.CommentPublisher;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Single renderer for Job Summary and PR comment from one JSON model. */
public final class MarkdownRenderer {
  public String render(JsonNode aggregate, JsonNode beforeAggregate, String runUrl, boolean compact) {
    StringBuilder sb = new StringBuilder();
    sb.append(CommentPublisher.MARKER).append('\n');
    sb.append("## RGM quality report\n\n");
    String overall = text(aggregate, "overallStatus");
    sb.append("**CI status:** ").append(overall == null ? "unknown" : overall).append('\n');
    if (aggregate.hasNonNull("primaryFailure")) {
      sb.append('\n').append("_Primary failure:_ ").append(aggregate.get("primaryFailure").asText()).append('\n');
    }
    JsonNode modules = aggregate.path("modules");
    String baseSha = firstModuleField(modules, "baseSha");
    String headSha = firstModuleField(modules, "headSha");
    String analyzedSha = firstModuleField(modules, "analyzedSha");
    sb.append('\n');
    sb.append("| Ref | SHA |\n|---|---|\n");
    sb.append("| base | `").append(shortSha(baseSha)).append("` |\n");
    sb.append("| head | `").append(shortSha(headSha)).append("` |\n");
    sb.append("| analyzed | `").append(shortSha(analyzedSha)).append("` |\n\n");

    sb.append("### Module checks\n\n");
    sb.append("| Module | Job | Duration |\n|---|---|---|\n");
    JsonNode statuses = aggregate.path("moduleStatuses");
    for (String module : new String[] {"collector-contracts", "backend", "github-collector", "frontend"}) {
      String conclusion = statuses.path(module).asText("unknown");
      JsonNode report = modules.path(module);
      String duration =
          report.has("durationSeconds")
              ? String.format(Locale.ROOT, "%.0fs", report.get("durationSeconds").asDouble())
              : "—";
      sb.append("| ")
          .append(module)
          .append(" | ")
          .append(conclusion)
          .append(" | ")
          .append(duration)
          .append(" |\n");
    }
    sb.append('\n');

    sb.append("### Functional module sizes\n\n");
    sb.append("| Module | Files | Types | Methods | Ctors | NCSS |\n|---|---|---|---|---|---|\n");
    for (String module : new String[] {"collector-contracts", "backend", "github-collector", "frontend"}) {
      appendSizeRow(sb, module, modules.path(module));
    }
    sb.append('\n');

    JsonNode comparableBefore = comparableBaseline(aggregate, beforeAggregate, sb);

    sb.append("### Metrics (before → after → Δ)\n\n");
    sb.append("| Module | Metric | Before | After | Δ |\n|---|---|---|---|---|\n");
    for (String module : new String[] {"collector-contracts", "backend", "github-collector", "frontend"}) {
      JsonNode after = modules.path(module);
      JsonNode before =
          comparableBefore == null ? null : comparableBefore.path("modules").path(module);
      appendMetricRow(
          sb,
          module,
          "LINE %",
          coverageCell(before, lineKey(module)),
          coverageCell(after, lineKey(module)));
      appendMetricRow(
          sb,
          module,
          "BRANCH %",
          coverageCell(before, branchKey(module)),
          coverageCell(after, branchKey(module)));
      if (!"frontend".equals(module)) {
        appendMetricRow(sb, module, "PIT native %", pitNativeCell(before), pitNativeCell(after));
        appendMetricRow(
            sb,
            module,
            "max CYCLO",
            complexityCell(before, "maxCyclomatic"),
            complexityCell(after, "maxCyclomatic"));
        appendMetricRow(
            sb,
            module,
            "max Cognitive",
            complexityCell(before, "maxCognitive"),
            complexityCell(after, "maxCognitive"));
        appendMetricRow(
            sb, module, "max WMC", complexityCell(before, "maxWmc"), complexityCell(after, "maxWmc"));
        appendMetricRow(
            sb, module, "NCSS", complexityCell(before, "ncss"), complexityCell(after, "ncss"));
      } else {
        sb.append("| frontend | PIT / Java complexity | N/A | ")
            .append(missingReason(after, "complexity", "Java PMD metrics not applicable to frontend"))
            .append(" | — |\n");
      }
    }
    sb.append('\n');

    if (!compact) {
      sb.append("### Notes\n\n");
      sb.append("- Comparison is informational; negative deltas do not fail CI.\n");
      sb.append("- Java metrics come from fresh `clean verify` artifacts; frontend from Vitest LCOV.\n");
      sb.append("- Missing cells show the metric status reason from the versioned JSON.\n");
      if (runUrl != null) {
        sb.append("- Workflow run: ").append(runUrl).append('\n');
      }
      sb.append("- Full JSON is attached as workflow artifacts.\n");
    } else if (runUrl != null) {
      sb.append("Run: ").append(runUrl).append('\n');
    }
    return sb.toString();
  }

  private static JsonNode comparableBaseline(
      JsonNode aggregate, JsonNode beforeAggregate, StringBuilder sb) {
    if (beforeAggregate == null || beforeAggregate.isNull() || beforeAggregate.isMissingNode()) {
      return null;
    }
    String afterFp = firstModuleField(aggregate.path("modules"), "measurementFingerprint");
    String beforeFp = firstModuleField(beforeAggregate.path("modules"), "measurementFingerprint");
    if (afterFp == null || beforeFp == null || !Objects.equals(afterFp, beforeFp)) {
      sb.append("_Baseline deltas omitted: methodology fingerprint mismatch");
      if (beforeFp != null || afterFp != null) {
        sb.append(" (before=`")
            .append(shortSha(beforeFp))
            .append("`, after=`")
            .append(shortSha(afterFp))
            .append("`)");
      }
      sb.append("._\n\n");
      return null;
    }
    return beforeAggregate;
  }

  private static void appendSizeRow(StringBuilder sb, String module, JsonNode report) {
    sb.append("| ").append(module).append(" | ");
    if (report == null || report.isMissingNode()) {
      sb.append("— | — | — | — | — |\n");
      return;
    }
    if ("frontend".equals(module)) {
      sb.append("N/A | N/A | N/A | N/A | N/A |\n");
      return;
    }
    JsonNode complexity = report.path("metrics").path("complexity");
    String status = complexity.path("status").asText("");
    if (!"measured".equals(status)) {
      String reason = complexity.path("reason").asText(status.isBlank() ? "complexity unavailable" : status);
      sb.append(escapeCell(reason))
          .append(" | — | — | — | — |\n");
      return;
    }
    sb.append(intOrDash(complexity, "files"))
        .append(" | ")
        .append(intOrDash(complexity, "types"))
        .append(" | ")
        .append(intOrDash(complexity, "methods"))
        .append(" | ")
        .append(intOrDash(complexity, "constructors"))
        .append(" | ")
        .append(intOrDash(complexity, "ncss"))
        .append(" |\n");
  }

  private static String lineKey(String module) {
    return "frontend".equals(module) ? "lcovLine" : "jacocoLine";
  }

  private static String branchKey(String module) {
    return "frontend".equals(module) ? "lcovBranch" : "jacocoBranch";
  }

  private static void appendMetricRow(
      StringBuilder sb, String module, String metric, Cell before, Cell after) {
    sb.append("| ")
        .append(module)
        .append(" | ")
        .append(metric)
        .append(" | ")
        .append(before.display())
        .append(" | ")
        .append(after.display())
        .append(" | ")
        .append(delta(before.value(), after.value()))
        .append(" |\n");
  }

  private record Cell(Double value, String display) {
    static Cell of(Double value) {
      return new Cell(value, value == null ? "—" : String.format(Locale.ROOT, "%.1f", value));
    }

    static Cell missing(String reason) {
      return new Cell(null, escapeCell(reason == null || reason.isBlank() ? "—" : reason));
    }
  }

  private static Cell coverageCell(JsonNode module, String key) {
    if (module == null || module.isMissingNode()) {
      return Cell.missing("no module report");
    }
    JsonNode node = module.path("metrics").path(key);
    if (node.isMissingNode() || node.isNull()) {
      return Cell.missing("metric absent");
    }
    String status = node.path("status").asText("");
    if (!"measured".equals(status)) {
      return Cell.missing(missingReasonFromNode(node, status));
    }
    if (node.has("percent") && !node.get("percent").isNull()) {
      return Cell.of(node.get("percent").asDouble());
    }
    return Cell.missing("percent absent");
  }

  private static Cell pitNativeCell(JsonNode module) {
    if (module == null || module.isMissingNode()) {
      return Cell.missing("no module report");
    }
    JsonNode pit = module.path("metrics").path("pit");
    if (pit.isMissingNode() || pit.isNull()) {
      return Cell.missing("PIT absent");
    }
    String status = pit.path("status").asText("");
    if (!"measured".equals(status)) {
      return Cell.missing(missingReasonFromNode(pit, status));
    }
    if (!pit.has("nativeScorePercent") || pit.get("nativeScorePercent").isNull()) {
      return Cell.missing("nativeScorePercent absent");
    }
    return Cell.of(pit.get("nativeScorePercent").asDouble());
  }

  private static Cell complexityCell(JsonNode module, String field) {
    if (module == null || module.isMissingNode()) {
      return Cell.missing("no module report");
    }
    JsonNode c = module.path("metrics").path("complexity");
    if (c.isMissingNode() || c.isNull()) {
      return Cell.missing("complexity absent");
    }
    String status = c.path("status").asText("");
    if (!"measured".equals(status)) {
      return Cell.missing(missingReasonFromNode(c, status));
    }
    JsonNode value = c.path(field);
    if (value.isMissingNode() || value.isNull()) {
      return Cell.missing(field + " absent");
    }
    return Cell.of(value.asDouble());
  }

  private static String missingReason(JsonNode module, String metricKey, String fallback) {
    if (module == null || module.isMissingNode()) {
      return escapeCell(fallback);
    }
    JsonNode node = module.path("metrics").path(metricKey);
    return escapeCell(missingReasonFromNode(node, fallback));
  }

  private static String missingReasonFromNode(JsonNode node, String fallback) {
    if (node != null && node.hasNonNull("reason") && !node.get("reason").asText().isBlank()) {
      return node.get("reason").asText();
    }
    if (node != null && node.hasNonNull("status")) {
      return node.get("status").asText();
    }
    return fallback == null || fallback.isBlank() ? "unavailable" : fallback;
  }

  private static String delta(Double before, Double after) {
    if (before == null || after == null) {
      return "—";
    }
    double d = after - before;
    return String.format(Locale.ROOT, "%+.1f", d);
  }

  private static String intOrDash(JsonNode node, String field) {
    JsonNode v = node.path(field);
    if (v.isMissingNode() || v.isNull()) {
      return "—";
    }
    return Integer.toString(v.asInt());
  }

  private static String firstModuleField(JsonNode modules, String field) {
    if (modules == null || !modules.isObject()) {
      return null;
    }
    Iterator<Map.Entry<String, JsonNode>> it = modules.fields();
    while (it.hasNext()) {
      JsonNode n = it.next().getValue();
      if (n.hasNonNull(field)) {
        return n.get(field).asText();
      }
    }
    return null;
  }

  private static String shortSha(String sha) {
    if (sha == null || sha.isBlank()) {
      return "unknown";
    }
    return sha.length() <= 12 ? sha : sha.substring(0, 12);
  }

  private static String text(JsonNode node, String field) {
    return node.hasNonNull(field) ? node.get(field).asText() : null;
  }

  private static String escapeCell(String raw) {
    return raw.replace("|", "\\|").replace("\n", " ");
  }
}
