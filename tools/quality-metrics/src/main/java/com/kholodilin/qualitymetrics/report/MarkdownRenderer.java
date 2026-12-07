package com.kholodilin.qualitymetrics.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.kholodilin.qualitymetrics.publish.CommentPublisher;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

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

    sb.append("### Metrics (before → after → Δ)\n\n");
    sb.append("| Module | Metric | Before | After | Δ |\n|---|---|---|---|---|\n");
    for (String module : new String[] {"collector-contracts", "backend", "github-collector", "frontend"}) {
      JsonNode after = modules.path(module);
      JsonNode before =
          beforeAggregate == null ? null : beforeAggregate.path("modules").path(module);
      appendMetricRow(sb, module, "LINE %", coveragePercent(before, lineKey(module)), coveragePercent(after, lineKey(module)));
      appendMetricRow(
          sb, module, "BRANCH %", coveragePercent(before, branchKey(module)), coveragePercent(after, branchKey(module)));
      if (!"frontend".equals(module)) {
        appendMetricRow(sb, module, "PIT native %", pitNative(before), pitNative(after));
        appendMetricRow(sb, module, "max CYCLO", complexity(before, "maxCyclomatic"), complexity(after, "maxCyclomatic"));
      } else {
        sb.append("| frontend | PIT / Java complexity | N/A | N/A | — |\n");
      }
    }
    sb.append('\n');

    if (!compact) {
      sb.append("### Notes\n\n");
      sb.append("- Comparison is informational; negative deltas do not fail CI.\n");
      sb.append("- Java metrics come from fresh `clean verify` artifacts; frontend from Vitest LCOV.\n");
      if (runUrl != null) {
        sb.append("- Workflow run: ").append(runUrl).append('\n');
      }
      sb.append("- Full JSON is attached as workflow artifacts.\n");
    } else if (runUrl != null) {
      sb.append("Run: ").append(runUrl).append('\n');
    }
    return sb.toString();
  }

  private static String lineKey(String module) {
    return "frontend".equals(module) ? "lcovLine" : "jacocoLine";
  }

  private static String branchKey(String module) {
    return "frontend".equals(module) ? "lcovBranch" : "jacocoBranch";
  }

  private static void appendMetricRow(
      StringBuilder sb, String module, String metric, Double before, Double after) {
    sb.append("| ")
        .append(module)
        .append(" | ")
        .append(metric)
        .append(" | ")
        .append(fmt(before))
        .append(" | ")
        .append(fmt(after))
        .append(" | ")
        .append(delta(before, after))
        .append(" |\n");
  }

  private static Double coveragePercent(JsonNode module, String key) {
    if (module == null || module.isMissingNode()) {
      return null;
    }
    JsonNode node = module.path("metrics").path(key);
    if (!"measured".equals(node.path("status").asText())) {
      return null;
    }
    if (node.has("percent") && !node.get("percent").isNull()) {
      return node.get("percent").asDouble();
    }
    return null;
  }

  private static Double pitNative(JsonNode module) {
    if (module == null || module.isMissingNode()) {
      return null;
    }
    JsonNode pit = module.path("metrics").path("pit");
    if (!pit.has("nativeScorePercent") || pit.get("nativeScorePercent").isNull()) {
      return null;
    }
    return pit.get("nativeScorePercent").asDouble();
  }

  private static Double complexity(JsonNode module, String field) {
    if (module == null || module.isMissingNode()) {
      return null;
    }
    JsonNode c = module.path("metrics").path("complexity").path(field);
    return c.isMissingNode() || c.isNull() ? null : c.asDouble();
  }

  private static String fmt(Double v) {
    return v == null ? "—" : String.format(Locale.ROOT, "%.1f", v);
  }

  private static String delta(Double before, Double after) {
    if (before == null || after == null) {
      return "—";
    }
    double d = after - before;
    return String.format(Locale.ROOT, "%+.1f pp", d);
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
}
