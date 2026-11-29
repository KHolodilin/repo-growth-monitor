package com.kholodilin.repogrowth.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Layer mutation-score gate for badges.
 *
 * <p>Runs only when a PIT {@code mutations.xml} is present. Generate one with:
 *
 * <pre>
 * mvn -B -pl backend -am org.pitest:pitest-maven:mutationCoverage@pitest-badges
 * # or full module PIT (slower):
 * mvn -B -pl backend -am org.pitest:pitest-maven:mutationCoverage
 * </pre>
 *
 * Prefers {@code backend/target/pit-reports-badges/mutations.xml} (badges-scoped) over the global
 * {@code pit-reports} tree so layer scoring is not diluted by an older full-module run.
 */
class BadgesMutationLayerGateIT {

  @Test
  void badgesLayersMeetMutationThreshold() throws Exception {
    Path report = resolveReport();
    assumeTrue(
        report != null && Files.isRegularFile(report),
        () ->
            "PIT mutations.xml not found under target/pit-reports-badges or target/pit-reports;"
                + " skip layer gate (run pitest-badges first)");

    Map<String, BadgesMutationScoreParser.LayerScore> scores =
        BadgesMutationScoreParser.parse(report);
    Map<String, BadgesMutationScoreParser.LayerScore> failing =
        BadgesMutationScoreParser.failingLayers(
            scores, BadgesMutationScoreParser.DEFAULT_THRESHOLD);

    assertThat(failing)
        .as(
            "Badges layer mutation score must be ≥ %.0f%% (detected/(detected+survived)); failing:"
                + " %s",
            BadgesMutationScoreParser.DEFAULT_THRESHOLD * 100, failing.values())
        .isEmpty();
  }

  private static Path resolveReport() {
    Path moduleRoot = Path.of("").toAbsolutePath();
    // Prefer badges-scoped report (Surefire cwd is backend/).
    Path badges = moduleRoot.resolve("target/pit-reports-badges/mutations.xml");
    if (Files.isRegularFile(badges)) {
      return badges;
    }
    Path global = moduleRoot.resolve("target/pit-reports/mutations.xml");
    if (Files.isRegularFile(global)) {
      return global;
    }
    Path fromRepoBadges = moduleRoot.resolve("backend/target/pit-reports-badges/mutations.xml");
    if (Files.isRegularFile(fromRepoBadges)) {
      return fromRepoBadges;
    }
    Path fromRepo = moduleRoot.resolve("backend/target/pit-reports/mutations.xml");
    if (Files.isRegularFile(fromRepo)) {
      return fromRepo;
    }
    return null;
  }
}
