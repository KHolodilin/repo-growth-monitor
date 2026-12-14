package com.kholodilin.repogrowth.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.administration.controller.AdministrationController;
import com.kholodilin.repogrowth.administration.controller.RepositoryController;
import com.kholodilin.repogrowth.administration.service.OperatorAccess;
import com.kholodilin.repogrowth.badges.model.BadgeRecord;
import com.kholodilin.repogrowth.badges.model.BadgesSettings;
import com.kholodilin.repogrowth.badges.model.BadgeTheme;
import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.repository.BadgeJdbcRepository;
import com.kholodilin.repogrowth.badges.service.BadgeConfigValidator;
import com.kholodilin.repogrowth.badges.service.BadgeImageService;
import com.kholodilin.repogrowth.badges.service.BadgeRedirectDestination;
import com.kholodilin.repogrowth.badges.service.BadgeRedirectService;
import com.kholodilin.repogrowth.badges.service.BadgeWidgetService;
import com.kholodilin.repogrowth.badges.service.tracking.BadgeClickTracker;
import com.kholodilin.repogrowth.badges.util.TopRepositoriesConfigBuilder;
import com.kholodilin.repogrowth.badges.util.render.BadgePeriodLabels;
import com.kholodilin.repogrowth.catalog.controller.PublicPageController;
import com.kholodilin.repogrowth.catalog.model.ActivityStatus;
import com.kholodilin.repogrowth.catalog.model.Repository;
import com.kholodilin.repogrowth.catalog.model.RepositorySignals;
import com.kholodilin.repogrowth.catalog.service.ActivityClassifier;
import com.kholodilin.repogrowth.catalog.service.PublicHtmlService;
import com.kholodilin.repogrowth.catalog.service.RepositoryHealthService;
import com.kholodilin.repogrowth.catalog.service.RepositoryService;
import com.kholodilin.repogrowth.collection.configuration.DataSourceTransactionContext;
import com.kholodilin.repogrowth.collection.configuration.OrchestrationProperties;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.common.model.AppSettings;
import com.kholodilin.repogrowth.common.model.period.Period;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class ReleasePatchCoverageGapsTest {

  @Test
  void orchestrationPropertiesRejectInvalidNodesAndCoverDefaults() {
    OrchestrationProperties defaults =
        new OrchestrationProperties(
            true, null, null, null, null, null, null, null, false, null, null);
    assertThat(defaults.defaultPool()).isEqualTo("default");
    assertThat(defaults.destinationRef()).isEqualTo("rgm-results");
    assertThat(defaults.nodes()).isEmpty();
    assertThat(defaults.toSettings().nodes()).isEmpty();

    OrchestrationProperties.Node https =
        new OrchestrationProperties.Node(
            "node-a", "default", URI.create("https://collector.example"), true, "token");
    assertThat(https.resolveToken()).isNull();
    assertThat(https.toString()).contains("REDACTED");

    assertThatThrownBy(
            () ->
                new OrchestrationProperties(
                    true,
                    "default",
                    "rgm-results",
                    Duration.ZERO,
                    Duration.ofSeconds(30),
                    Duration.ofSeconds(5),
                    Duration.ofSeconds(3),
                    Duration.ofSeconds(10),
                    false,
                    List.of(),
                    List.of()))
        .isInstanceOf(IllegalArgumentException.class);

    assertThatThrownBy(
            () ->
                new OrchestrationProperties(
                    true,
                    "default",
                    "rgm-results",
                    Duration.ofHours(1),
                    Duration.ofSeconds(5),
                    Duration.ofSeconds(5),
                    Duration.ofSeconds(3),
                    Duration.ofSeconds(10),
                    false,
                    List.of(),
                    List.of()))
        .hasMessageContaining("Dispatch lease");

    OrchestrationProperties.Node duplicate =
        new OrchestrationProperties.Node(
            "node-a", "default", URI.create("https://collector.example"), true, "token", "a".repeat(32));
    assertThatThrownBy(
            () ->
                properties(
                    List.of(
                        duplicate,
                        new OrchestrationProperties.Node(
                            "node-a",
                            "default",
                            URI.create("https://other.example"),
                            true,
                            "token"))))
        .hasMessageContaining("Duplicate");

    assertThatThrownBy(
            () ->
                properties(
                    List.of(
                        new OrchestrationProperties.Node(
                            "node-a",
                            "default",
                            URI.create("https://collector.example"),
                            true,
                            "token",
                            "short"))))
        .hasMessageContaining("resolve tokens");

    assertThatThrownBy(
            () ->
                properties(
                    List.of(
                        new OrchestrationProperties.Node(
                            "node-a",
                            "default",
                            URI.create("https://collector.example"),
                            true,
                            "token",
                            "b".repeat(32)),
                        new OrchestrationProperties.Node(
                            "node-b",
                            "default",
                            URI.create("https://other.example"),
                            true,
                            "token",
                            "b".repeat(32)))))
        .hasMessageContaining("resolve tokens");

    assertThatThrownBy(
            () ->
                properties(
                    List.of(
                        new OrchestrationProperties.Node(
                            "node-a",
                            "default",
                            URI.create("http://collector.example"),
                            true,
                            "token"))))
        .hasMessageContaining("HTTPS");

    OrchestrationProperties httpAllowed =
        new OrchestrationProperties(
            false,
            "default",
            "rgm-results",
            Duration.ofHours(1),
            Duration.ofSeconds(30),
            Duration.ofSeconds(5),
            Duration.ofSeconds(3),
            Duration.ofSeconds(10),
            true,
            List.of(
                new OrchestrationProperties.Node(
                    "node-a", "pool", URI.create("http://collector.example"), true, "token")),
            List.of(new OrchestrationProperties.Route("acme", "9", "pool")));
    assertThat(httpAllowed.toSettings().allowHttp()).isTrue();

    assertThatThrownBy(
            () ->
                new OrchestrationProperties.Node(
                    "bad key", "default", URI.create("https://collector.example"), true, "token"))
        .hasMessageContaining("Invalid collector");
    assertThatThrownBy(
            () ->
                new OrchestrationProperties.Node(
                    "node-a", " ", URI.create("https://collector.example"), true, "token"))
        .hasMessageContaining("Invalid collector");
    assertThatThrownBy(
            () ->
                new OrchestrationProperties.Node(
                    "node-a", "p".repeat(65), URI.create("https://collector.example"), true, "token"))
        .hasMessageContaining("Invalid collector");
  }

  @Test
  void badgePeriodLabelsCoverKnownAndFallbackWires() {
    assertThatThrownBy(() -> BadgePeriodLabels.periodLabel(Period.D1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(BadgePeriodLabels.periodLabel(Period.D7)).isEqualTo("Last 7 days");
    assertThat(BadgePeriodLabels.periodLabel(Period.D30)).isEqualTo("Last 30 days");
    assertThat(BadgePeriodLabels.periodLabel(Period.D90)).isEqualTo("Last 90 days");
    assertThat(BadgePeriodLabels.periodLabel(Period.Y1)).isEqualTo("Last year");
    assertThat(BadgePeriodLabels.periodLabel(Period.ALL)).isEqualTo("All time");
    assertThat(BadgePeriodLabels.periodLabelFromWire(null)).isEmpty();
    assertThat(BadgePeriodLabels.periodLabelFromWire("  ")).isEmpty();
    assertThat(BadgePeriodLabels.periodLabelFromWire("7D")).isEqualTo("Last 7 days");
    assertThat(BadgePeriodLabels.periodLabelFromWire("30d")).isEqualTo("Last 30 days");
    assertThat(BadgePeriodLabels.periodLabelFromWire("90d")).isEqualTo("Last 90 days");
    assertThat(BadgePeriodLabels.periodLabelFromWire("1y")).isEqualTo("Last year");
    assertThat(BadgePeriodLabels.periodLabelFromWire("all")).isEqualTo("All time");
    assertThat(BadgePeriodLabels.periodLabelFromWire("custom")).isEqualTo("custom");
  }

  @Test
  void topRepositoryConfigBuilderUsesDefaultsAndExplicitFlags() {
    var defaults =
        TopRepositoriesConfigBuilder.create(null, null, null, null, null, null, null, null, null, null, null, null);
    assertThat(defaults.showDescription()).isTrue();
    var explicit =
        TopRepositoriesConfigBuilder.create(
            3, "manual", "stars", List.of(1L), false, false, false, false, false, false, false, false);
    assertThat(explicit.count()).isEqualTo(3);
    assertThat(explicit.showDescription()).isFalse();
    assertThat(explicit.showLanguage()).isFalse();
    var enabled =
        TopRepositoriesConfigBuilder.create(
            2, "automatic", "stars", List.of(), true, true, true, true, true, true, true, true);
    assertThat(enabled.showDescription()).isTrue();
    assertThat(enabled.showComparisonBars()).isTrue();
  }

  @Test
  void transactionContextRequiresOwningDatasource() {
    DataSource dataSource = mock(DataSource.class);
    DataSourceTransactionContext context = new DataSourceTransactionContext(dataSource);
    assertThat(context.isActive()).isFalse();
    assertThatThrownBy(() -> context.afterCommit(() -> {}))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Owning datasource");

    org.springframework.jdbc.datasource.ConnectionHolder holder =
        new org.springframework.jdbc.datasource.ConnectionHolder(mock(java.sql.Connection.class)) {
          {
            setTransactionActive(true);
          }
        };
    org.springframework.transaction.support.TransactionSynchronizationManager.bindResource(
        dataSource, holder);
    org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
    try {
      assertThat(context.isActive()).isTrue();
      boolean[] ran = {false};
      context.afterCommit(() -> ran[0] = true);
      for (var sync :
          org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations()) {
        sync.afterCommit();
      }
      assertThat(ran[0]).isTrue();
    } finally {
      org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
      org.springframework.transaction.support.TransactionSynchronizationManager.unbindResource(dataSource);
    }
  }

  @Test
  void administrationAndRepositoryControllersCoverHiddenPrivateRows() {
    OperatorAccess access = mock(OperatorAccess.class);
    RepositoryService repositories = mock(RepositoryService.class);
    RepositoryHealthService health = mock(RepositoryHealthService.class);
    ActivityClassifier activity = mock(ActivityClassifier.class);
    AdministrationController admin = new AdministrationController(access, repositories);
    Repository updated = repository("PUBLIC");
    when(repositories.setTracking(13L, true)).thenReturn(updated);
    var result = admin.tracking(13L, new AdministrationController.TrackingBody(true));
    assertThat(result.repositoryId()).isEqualTo("13");
    assertThat(result.trackingEnabled()).isTrue();
    verify(access).requireMutate(13L);

    RepositoryController controller =
        new RepositoryController(repositories, health, activity, access);
    when(access.canSeePrivateRepositories()).thenReturn(false);
    when(access.assignedOwnerIds()).thenReturn(Set.of(1L));
    when(repositories.list(false)).thenReturn(List.of(repository("PRIVATE"), repository("PUBLIC")));
    when(repositories.signalsFor(any())).thenReturn(Map.of(13L, signals()));
    when(repositories.owner(1L))
        .thenReturn(
            new com.kholodilin.repogrowth.catalog.model.GitHubOwner(
                1L, 1L, "acme", com.kholodilin.repogrowth.catalog.model.OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH));
    when(repositories.topics(13L)).thenReturn(List.of());
    when(health.forRepository(any())).thenReturn(null);
    when(activity.classify(anyBoolean(), any())).thenReturn(ActivityStatus.ACTIVE);
    assertThat(controller.list(false)).hasSize(1);

    when(repositories.get(13L)).thenReturn(repository("PRIVATE"));
    assertThatThrownBy(() -> controller.get(13L))
        .isInstanceOf(ApiException.class);
    when(access.canSeePrivateRepositories()).thenReturn(true);
    when(access.assignedOwnerIds()).thenReturn(Set.of(1L));
    when(repositories.signalsFor(List.of(13L))).thenReturn(Map.of(13L, signals()));
    assertThat(controller.get(13L).id()).isEqualTo(13L);
  }

  @Test
  void badgeRedirectFallsBackWhenBaseUrlsAreBlankAndIgnoresClickFailures() {
    BadgeJdbcRepository badges = mock(BadgeJdbcRepository.class);
    BadgeClickTracker clicks = mock(BadgeClickTracker.class);
    RepositoryService repositories = mock(RepositoryService.class);
    Bucket bucket =
        Bucket.builder()
            .addLimit(Bandwidth.builder().capacity(10).refillGreedy(10, Duration.ofMinutes(1)).build())
            .build();
    BadgeRedirectService service =
        new BadgeRedirectService(
            badges,
            clicks,
            new AppSettings("UTC", "  ", null),
            new BadgesSettings("https://override.example/", 100, Duration.ofMinutes(1), 1000, 30),
            bucket,
            new BadgeRedirectDestination(repositories));
    BadgeRecord badge = badge();
    when(badges.findByPublicId("abc")).thenReturn(Optional.of(badge));
    when(repositories.owner(1L))
        .thenReturn(
            new com.kholodilin.repogrowth.catalog.model.GitHubOwner(
                1L, 1L, "owner", com.kholodilin.repogrowth.catalog.model.OwnerType.USER, null, null, Instant.EPOCH, Instant.EPOCH));
    when(repositories.get(7L)).thenReturn(repository("PUBLIC"));
    doThrow(new IllegalStateException("analytics")).when(clicks).track(anyLong());
    assertThat(service.redirect("abc", true).toString()).contains("override.example");

    BadgeRedirectService blank =
        new BadgeRedirectService(
            badges,
            clicks,
            new AppSettings("UTC", null, null),
            new BadgesSettings("  ", 100, Duration.ofMinutes(1), 1000, 30),
            bucket,
            new BadgeRedirectDestination(repositories));
    assertThat(blank.redirect("abc", false)).isNotNull();
  }

  @Test
  void publicBadgeControllerCoversBotsWidgetsAndMissingRequestContext() {
    BadgeImageService images = mock(BadgeImageService.class);
    BadgeWidgetService widgets = mock(BadgeWidgetService.class);
    BadgeRedirectService redirects = mock(BadgeRedirectService.class);
    BadgeConfigValidator validator = mock(BadgeConfigValidator.class);
    var controller =
        new com.kholodilin.repogrowth.badges.controller.BadgePublicController(
            images, widgets, redirects, validator);
    when(images.image(eq("abc"), any(), any(), anyBoolean()))
        .thenReturn(new BadgeImageService.ImageResult("<svg/>", "\"etag\""));
    when(widgets.widget(eq("abc"), any(), any(), anyBoolean()))
        .thenReturn(new BadgeWidgetService.WidgetResult("<html></html>", "\"w\""));

    RequestContextHolder.resetRequestAttributes();
    assertThat(controller.image("abc", null, null, null, "spider").getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(controller.image("abc", null, null, "\"other\"", "crawl").getStatusCode())
        .isEqualTo(HttpStatus.OK);

    MockHttpServletRequest head = new MockHttpServletRequest("HEAD", "/api/v1/badges/abc/widget.html");
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(head));
    assertThat(controller.widget("abc", null, null, "\"w\"", null).getStatusCode())
        .isEqualTo(HttpStatus.NOT_MODIFIED);
    assertThat(controller.widget("abc", null, null, null, "github-camo").getBody()).isNull();
    RequestContextHolder.resetRequestAttributes();
  }

  private static OrchestrationProperties properties(List<OrchestrationProperties.Node> nodes) {
    return new OrchestrationProperties(
        true,
        "default",
        "rgm-results",
        Duration.ofHours(1),
        Duration.ofSeconds(30),
        Duration.ofSeconds(5),
        Duration.ofSeconds(3),
        Duration.ofSeconds(10),
        false,
        nodes,
        List.of());
  }

  private static Repository repository(String visibility) {
    Instant now = Instant.parse("2026-11-01T00:00:00Z");
    return new Repository(
        13L, 99L, 1L, "outbox", "acme/outbox", "desc", visibility, "main", "Java", false, false, 21, 0, 16, 1,
        7, true, now, now, now, now, null, null, now, now);
  }

  private static RepositorySignals signals() {
    Instant now = Instant.parse("2026-11-01T00:00:00Z");
    return new RepositorySignals(true, false);
  }

  private static BadgeRecord badge() {
    Instant now = Instant.EPOCH;
    return new BadgeRecord(
        4L, "abc", 1L, 7L, null, BadgeType.REPOSITORY, BadgeTheme.LIGHT, Period.D7, "{}", true, 1L, 0L, 0L, now, now);
  }

  private static final class MissingResource extends ByteArrayResource {
    MissingResource() {
      super(new byte[0]);
    }

    @Override
    public boolean exists() {
      return false;
    }
  }
}
