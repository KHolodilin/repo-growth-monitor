package com.kholodilin.repogrowth.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BadgesMutationScoreParserTest {

  @Test
  void groupsByLayerAndComputesDetectedSurvivedNoCoverage() throws Exception {
    String xml =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <mutations>
          <mutation status="KILLED">
            <mutatedClass>com.kholodilin.repogrowth.badges.controller.BadgeAdminController</mutatedClass>
          </mutation>
          <mutation status="SURVIVED">
            <mutatedClass>com.kholodilin.repogrowth.badges.controller.BadgePublicController</mutatedClass>
          </mutation>
          <mutation status="TIMED_OUT">
            <mutatedClass>com.kholodilin.repogrowth.badges.service.BadgeImageService</mutatedClass>
          </mutation>
          <mutation status="MEMORY_ERROR">
            <mutatedClass>com.kholodilin.repogrowth.badges.service.BadgeManagementService</mutatedClass>
          </mutation>
          <mutation status="RUN_ERROR">
            <mutatedClass>com.kholodilin.repogrowth.badges.service.render.CompactBadgeSvgRenderer</mutatedClass>
          </mutation>
          <mutation status="NON_VIABLE">
            <mutatedClass>com.kholodilin.repogrowth.badges.service.export.BadgeEmbedCodeService</mutatedClass>
          </mutation>
          <mutation status="SURVIVED">
            <mutatedClass>com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService</mutatedClass>
          </mutation>
          <mutation status="NO_COVERAGE">
            <mutatedClass>com.kholodilin.repogrowth.badges.service.metrics.BadgeMetricsSnapshotService</mutatedClass>
          </mutation>
          <mutation status="KILLED">
            <mutatedClass>com.kholodilin.repogrowth.badges.service.tracking.BadgeTrackingService</mutatedClass>
          </mutation>
          <mutation status="KILLED">
            <mutatedClass>com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository</mutatedClass>
          </mutation>
          <mutation status="SURVIVED">
            <mutatedClass>com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository</mutatedClass>
          </mutation>
          <mutation status="KILLED">
            <mutatedClass>com.kholodilin.repogrowth.badges.configuration.BadgesProperties</mutatedClass>
          </mutation>
          <mutation status="KILLED">
            <mutatedClass>com.kholodilin.repogrowth.other.NotBadges</mutatedClass>
          </mutation>
          <mutation status="CUSTOM_DETECTED">
            <mutatedClass>com.kholodilin.repogrowth.badges.configuration.BadgesProperties</mutatedClass>
          </mutation>
        </mutations>
        """;

    Map<String, BadgesMutationScoreParser.LayerScore> scores =
        BadgesMutationScoreParser.parse(
            new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

    BadgesMutationScoreParser.LayerScore controller =
        scores.get("com.kholodilin.repogrowth.badges.controller");
    assertThat(controller.detected()).isEqualTo(1);
    assertThat(controller.survived()).isEqualTo(1);
    assertThat(controller.score()).hasValueCloseTo(0.5, org.assertj.core.data.Offset.offset(1e-9));

    BadgesMutationScoreParser.LayerScore service =
        scores.get("com.kholodilin.repogrowth.badges.service");
    assertThat(service.detected()).isEqualTo(2);
    assertThat(service.survived()).isZero();
    assertThat(service.score()).hasValue(1.0);

    BadgesMutationScoreParser.LayerScore render =
        scores.get("com.kholodilin.repogrowth.badges.service.render");
    assertThat(render.detected()).isEqualTo(1);
    assertThat(render.survived()).isZero();

    BadgesMutationScoreParser.LayerScore export =
        scores.get("com.kholodilin.repogrowth.badges.service.export");
    assertThat(export.detected()).isEqualTo(1);

    BadgesMutationScoreParser.LayerScore metrics =
        scores.get("com.kholodilin.repogrowth.badges.service.metrics");
    assertThat(metrics.detected()).isZero();
    assertThat(metrics.survived()).isEqualTo(1);
    assertThat(metrics.noCoverage()).isEqualTo(1);
    assertThat(metrics.score()).hasValue(0.0);

    BadgesMutationScoreParser.LayerScore tracking =
        scores.get("com.kholodilin.repogrowth.badges.service.tracking");
    assertThat(tracking.detected()).isEqualTo(1);

    BadgesMutationScoreParser.LayerScore repository =
        scores.get("com.kholodilin.repogrowth.badges.repository");
    assertThat(repository.detected()).isEqualTo(1);
    assertThat(repository.survived()).isEqualTo(1);
    assertThat(repository.score()).hasValueCloseTo(0.5, org.assertj.core.data.Offset.offset(1e-9));

    BadgesMutationScoreParser.LayerScore configuration =
        scores.get("com.kholodilin.repogrowth.badges.configuration");
    assertThat(configuration.detected()).isEqualTo(2);
    assertThat(configuration.survived()).isZero();
  }

  @Test
  void emptyLayerIsNaAndPassesGate() throws Exception {
    String xml =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <mutations>
          <mutation status="KILLED">
            <mutatedClass>com.kholodilin.repogrowth.badges.controller.OnlyController</mutatedClass>
          </mutation>
        </mutations>
        """;
    Map<String, BadgesMutationScoreParser.LayerScore> scores =
        BadgesMutationScoreParser.parse(
            new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

    BadgesMutationScoreParser.LayerScore repository =
        scores.get("com.kholodilin.repogrowth.badges.repository");
    assertThat(repository.generated()).isZero();
    assertThat(repository.score()).isEmpty();
    assertThat(repository.passes(0.60)).isTrue();

    Map<String, BadgesMutationScoreParser.LayerScore> failing =
        BadgesMutationScoreParser.failingLayers(scores, 0.60);
    assertThat(failing).isEmpty();
  }

  @Test
  void failingLayersBelowThreshold() throws Exception {
    String xml =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <mutations>
          <mutation status="KILLED">
            <mutatedClass>com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository</mutatedClass>
          </mutation>
          <mutation status="SURVIVED">
            <mutatedClass>com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository</mutatedClass>
          </mutation>
          <mutation status="SURVIVED">
            <mutatedClass>com.kholodilin.repogrowth.badges.repository.BadgeAnalyticsJdbcRepository</mutatedClass>
          </mutation>
        </mutations>
        """;
    Map<String, BadgesMutationScoreParser.LayerScore> scores =
        BadgesMutationScoreParser.parse(
            new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    Map<String, BadgesMutationScoreParser.LayerScore> failing =
        BadgesMutationScoreParser.failingLayers(scores, 0.60);
    assertThat(failing).containsOnlyKeys("com.kholodilin.repogrowth.badges.repository");
    assertThat(failing.get("com.kholodilin.repogrowth.badges.repository").score())
        .hasValueCloseTo(1.0 / 3.0, org.assertj.core.data.Offset.offset(1e-9));
  }

  @Test
  void resolveLayerPrefersLongerServiceSubpackage() {
    assertThat(
            BadgesMutationScoreParser.resolveLayer(
                "com.kholodilin.repogrowth.badges.service.render.X"))
        .isEqualTo("com.kholodilin.repogrowth.badges.service.render");
    assertThat(BadgesMutationScoreParser.resolveLayer("com.kholodilin.repogrowth.badges.service.X"))
        .isEqualTo("com.kholodilin.repogrowth.badges.service");
    assertThat(BadgesMutationScoreParser.resolveLayer("com.kholodilin.repogrowth.catalog.X"))
        .isNull();
  }
}
