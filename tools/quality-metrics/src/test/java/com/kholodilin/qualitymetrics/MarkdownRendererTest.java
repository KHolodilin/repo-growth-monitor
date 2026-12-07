package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kholodilin.qualitymetrics.report.MarkdownRenderer;
import org.junit.jupiter.api.Test;

class MarkdownRendererTest {
  private final ObjectMapper mapper = new ObjectMapper();
  private final MarkdownRenderer renderer = new MarkdownRenderer();

  @Test
  void includesSizesCognitiveWmcNcssAndMissingReasons() {
    ObjectNode aggregate = mapper.createObjectNode();
    aggregate.put("overallStatus", "success");
    ObjectNode modules = aggregate.putObject("modules");
    ObjectNode backend = modules.putObject("backend");
    backend.put("baseSha", "bbbbbbbbbbbb");
    backend.put("headSha", "hhhhhhhhhhhh");
    backend.put("analyzedSha", "aaaaaaaaaaaa");
    backend.put("measurementFingerprint", "fp-same");
    backend.put("durationSeconds", 12);
    ObjectNode metrics = backend.putObject("metrics");
    ObjectNode line = metrics.putObject("jacocoLine");
    line.put("status", "measured").put("percent", 96.5);
    ObjectNode branch = metrics.putObject("jacocoBranch");
    branch.put("status", "error").put("reason", "report missing top-level BRANCH counter");
    ObjectNode pit = metrics.putObject("pit");
    pit.put("status", "measured").put("nativeScorePercent", 74);
    ObjectNode complexity = metrics.putObject("complexity");
    complexity
        .put("status", "measured")
        .put("files", 10)
        .put("types", 12)
        .put("methods", 40)
        .put("constructors", 8)
        .put("maxCyclomatic", 9)
        .put("maxCognitive", 7)
        .put("maxWmc", 15)
        .put("ncss", 320);
    aggregate.putObject("moduleStatuses").put("backend", "success");

    ObjectNode before = mapper.createObjectNode();
    ObjectNode beforeModules = before.putObject("modules");
    ObjectNode beforeBackend = beforeModules.putObject("backend");
    beforeBackend.put("measurementFingerprint", "fp-same");
    ObjectNode beforeMetrics = beforeBackend.putObject("metrics");
    beforeMetrics.putObject("jacocoLine").put("status", "measured").put("percent", 95.0);
    beforeMetrics.putObject("complexity").put("status", "measured").put("maxCognitive", 8).put("ncss", 300);

    String md = renderer.render(aggregate, before, "https://example.test/run", false);
    assertThat(md).contains("### Functional module sizes");
    assertThat(md).contains("| backend | 10 | 12 | 40 | 8 | 320 |");
    assertThat(md).contains("max Cognitive");
    assertThat(md).contains("max WMC");
    assertThat(md).contains("| backend | NCSS |");
    assertThat(md).contains("report missing top-level BRANCH counter");
  }

  @Test
  void omitsDeltasWhenFingerprintMismatch() {
    ObjectNode after = mapper.createObjectNode();
    after.put("overallStatus", "success");
    ObjectNode afterMod = after.putObject("modules").putObject("backend");
    afterMod.put("measurementFingerprint", "fp-after");
    afterMod.putObject("metrics").putObject("jacocoLine").put("status", "measured").put("percent", 90.0);
    after.putObject("moduleStatuses").put("backend", "success");

    ObjectNode before = mapper.createObjectNode();
    ObjectNode beforeMod = before.putObject("modules").putObject("backend");
    beforeMod.put("measurementFingerprint", "fp-before");
    beforeMod.putObject("metrics").putObject("jacocoLine").put("status", "measured").put("percent", 80.0);

    String md = renderer.render(after, before, null, true);
    assertThat(md).contains("methodology fingerprint mismatch");
    assertThat(md).doesNotContain("+10.0");
  }
}
