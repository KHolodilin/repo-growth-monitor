package com.kholodilin.repogrowth.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Post-PIT gates against the single backend {@code target/pit-reports/mutations.xml}.
 *
 * <p>Issue #257 collapsed scoped PIT executions into one parent {@code pitest-mutation} verify run.
 * Generate the report with {@code mvn -B -pl backend verify} (exactly one mutation analysis).
 * Backend Maven {@code mutationThreshold} is 0 so a whole-module score (~47%) does not fail verify;
 * these tests enforce the preserved zone floors (badges layers ≥60%, owner GitHub access ≥70%,
 * personal cabinet ≥71%). Do not prefer legacy {@code pit-reports-badges}/{@code
 * pit-reports-github-access}/{@code pit-reports-user-cabinet} trees — stale scoped XML must not
 * green-light CI.
 */
class BadgesMutationLayerGateIT {

  private static final double BADGES_LAYER_THRESHOLD = 0.60;
  private static final double GITHUB_ACCESS_THRESHOLD = 0.70;
  private static final double USER_CABINET_THRESHOLD = 0.71;

  private static final List<String> GITHUB_ACCESS_PREFIXES =
      List.of(
          "com.kholodilin.repogrowth.credentials.service.OwnerGitHubAccess",
          "com.kholodilin.repogrowth.identity.security.OwnerAccessPolicy",
          "com.kholodilin.repogrowth.identity.service.OwnerAdmin");

  private static final List<String> USER_CABINET_PREFIXES =
      List.of(
          "com.kholodilin.repogrowth.credentials.service.UserGitHubAccess",
          "com.kholodilin.repogrowth.credentials.service.UserMembership",
          "com.kholodilin.repogrowth.credentials.controller.UserGitHubAccess",
          "com.kholodilin.repogrowth.portfolio.service.UserCabinet",
          "com.kholodilin.repogrowth.portfolio.controller.UserCabinet",
          "com.kholodilin.repogrowth.identity.service.PersonalCabinetSignals");

  @Test
  void badgesLayersMeetMutationThreshold() throws Exception {
    Path report = requireReport();
    Map<String, BadgesMutationScoreParser.LayerScore> scores =
        BadgesMutationScoreParser.parse(report);
    Map<String, BadgesMutationScoreParser.LayerScore> failing =
        BadgesMutationScoreParser.failingLayers(scores, BADGES_LAYER_THRESHOLD);

    assertThat(failing)
        .as(
            "Badges layer mutation score must be ≥ %.0f%% (detected/(detected+survived)); failing:"
                + " %s",
            BADGES_LAYER_THRESHOLD * 100, failing.values())
        .isEmpty();
  }

  @Test
  void preservedScopeGatesMeetThresholdsOnUnifiedReport() throws Exception {
    Path report = requireReport();
    ScopeScore github = scorePrefixes(report, GITHUB_ACCESS_PREFIXES);
    ScopeScore cabinet = scorePrefixes(report, USER_CABINET_PREFIXES);

    assertThat(github.generated())
        .as("owner GitHub access classes must produce mutants in the unified PIT report")
        .isGreaterThan(0);
    assertThat(github.score())
        .as("owner GitHub access scope ≥ %.0f%%; actual %s", GITHUB_ACCESS_THRESHOLD * 100, github)
        .isGreaterThanOrEqualTo(GITHUB_ACCESS_THRESHOLD);

    assertThat(cabinet.generated())
        .as("personal cabinet classes must produce mutants in the unified PIT report")
        .isGreaterThan(0);
    assertThat(cabinet.score())
        .as("personal cabinet scope ≥ %.0f%%; actual %s", USER_CABINET_THRESHOLD * 100, cabinet)
        .isGreaterThanOrEqualTo(USER_CABINET_THRESHOLD);
  }

  private static Path requireReport() {
    Path report = resolveReport();
    // Ordinary `mvn test` must not fail before PIT has run (issue §18.1). CI mutation step runs
    // this class after `mvn -pl backend verify`, when the unified report must exist.
    assumeTrue(
        report != null && Files.isRegularFile(report),
        () ->
            "Unified PIT mutations.xml not found under target/pit-reports; skip gate until"
                + " `mvn -B -pl backend verify` produces it (no scoped-report fallback)");
    return report;
  }

  private static Path resolveReport() {
    Path moduleRoot = Path.of("").toAbsolutePath();
    Path global = moduleRoot.resolve("target/pit-reports/mutations.xml");
    if (Files.isRegularFile(global)) {
      return global;
    }
    Path fromRepo = moduleRoot.resolve("backend/target/pit-reports/mutations.xml");
    if (Files.isRegularFile(fromRepo)) {
      return fromRepo;
    }
    return null;
  }

  private static ScopeScore scorePrefixes(Path mutationsXml, List<String> prefixes)
      throws Exception {
    Set<String> prefixSet = Set.copyOf(prefixes);
    var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    factory.setExpandEntityReferences(false);
    var doc = factory.newDocumentBuilder().parse(Files.newInputStream(mutationsXml));
    var mutations = doc.getElementsByTagName("mutation");
    int detected = 0;
    int survived = 0;
    int generated = 0;
    for (int i = 0; i < mutations.getLength(); i++) {
      var mutation = (org.w3c.dom.Element) mutations.item(i);
      var classNodes = mutation.getElementsByTagName("mutatedClass");
      if (classNodes.getLength() == 0) {
        continue;
      }
      String mutatedClass = classNodes.item(0).getTextContent();
      if (mutatedClass == null || !matches(mutatedClass, prefixSet)) {
        continue;
      }
      String status = mutation.getAttribute("status");
      if ("NO_COVERAGE".equals(status)) {
        continue;
      }
      generated++;
      if ("SURVIVED".equals(status)) {
        survived++;
      } else {
        detected++;
      }
    }
    double score = generated == 0 ? 1.0 : (double) detected / (detected + survived);
    return new ScopeScore(detected, survived, generated, score);
  }

  private static boolean matches(String mutatedClass, Set<String> prefixes) {
    for (String prefix : prefixes) {
      if (mutatedClass.equals(prefix) || mutatedClass.startsWith(prefix)) {
        return true;
      }
    }
    return false;
  }

  private record ScopeScore(int detected, int survived, int generated, double score) {
    @Override
    public String toString() {
      Map<String, Object> view = new LinkedHashMap<>();
      view.put("detected", detected);
      view.put("survived", survived);
      view.put("generated", generated);
      view.put("score", score);
      return view.toString();
    }
  }
}
