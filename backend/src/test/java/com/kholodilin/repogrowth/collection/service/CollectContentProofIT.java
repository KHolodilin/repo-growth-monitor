package com.kholodilin.repogrowth.collection.service;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.contracts.CollectorProtocol.TrafficDay;
import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.repogrowth.credentials.service.CredentialVault;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.SecurityAuthorities;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import com.kholodilin.repogrowth.support.DemoSeedTestSupport;
import com.kholodilin.repogrowth.traffic.service.TrafficReadService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Plants a wrong traffic value on WireMock-mapped northstar/pulse-board, triggers collect via
 * {@link CollectionRequestService}, fetches the expected views from WireMock over HTTP, delivers
 * the result through the product callback endpoint, then asserts DB + API show that WireMock value.
 *
 * <p>Residual limit: github-collector is a separate process/module and is not embedded in backend
 * ITs. Closest in-repo pattern is backend manual request + HTTP {@code
 * /internal/v1/collector-results} delivery (same path CredentialVaultIT uses). The asserted views
 * count is read from WireMock, not a hand-built constant alone.
 */
@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.nodes[0].key=node-a",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://node-a.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].service-token=node-a-service-token-32chars!!!!",
      "rgm.orchestration.nodes[0].resolve-token=node-a-resolution-service-token-012345"
    })
@AutoConfigureMockMvc
class CollectContentProofIT extends AbstractPostgresTest {

  /** Matches wiremock/mappings/northstar-traffic-views.json pulse-board offset='-1 days'. */
  static final int WIREMOCK_T_MINUS_1_VIEWS = 124;

  /** Bearer for /internal/v1/collector-results uses resolve-token (see CollectorNodeSecurity). */
  static final String NODE_TOKEN = "node-a-resolution-service-token-012345";

  static WireMockServer githubMock = new WireMockServer(wireMockConfig().dynamicPort());

  static {
    githubMock.start();
  }

  @AfterAll
  static void stopGithubMock() {
    githubMock.stop();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired JdbcClient jdbcClient;
  @Autowired CollectionRequestService requests;
  @Autowired CredentialVault vault;
  @Autowired MockUserCatalog catalog;
  @Autowired OwnerAdminService ownerAdmins;
  @Autowired TrafficReadService trafficRead;
  @Autowired MockMvc mvc;
  @Autowired JsonMapper json;

  long repositoryId;
  LocalDate observeDay;

  @BeforeEach
  void setup() throws Exception {
    githubMock.resetAll();
    jdbc.execute(
        """
        TRUNCATE collector_node_health,collection_history_mapping,collector_snapshot_header,
          github_budget_receipt,github_request_permit,github_budget,github_credential_version,
          github_credential,repository_credential,collection_request_command,idempotency_records,
          collector_result_receipt,collector_dispatch,collection_attempt,collection_task,
          collection_request,collector_node RESTART IDENTITY
        """);
    wipeRepositoryData(jdbcClient);
    try (var connection = jdbc.getDataSource().getConnection()) {
      DemoSeedTestSupport.service(connection, DemoSeedSettings.ui(LocalDate.of(2026, 3, 9))).run();
    }
    repositoryId =
        jdbc.queryForObject("SELECT id FROM repository WHERE github_id = ?", Long.class, 91_001L);
    vault.rotate("mock-github", "mock-token", null);
    vault.bind(repositoryId, "mock-github");
    catalog.syncMissingUsers();
    AppUser admin = catalog.requireSynced("admin");
    long ownerId =
        jdbc.queryForObject(
            "SELECT owner_id FROM repository WHERE id = ?", Long.class, repositoryId);
    ownerAdmins.grant(admin.id(), ownerId);

    // Traffic API publishes through yesterday only — plant/collect on T-1.
    observeDay = LocalDate.now(java.time.ZoneOffset.UTC).minusDays(1);
    stubPulseBoardTrafficViews(observeDay);

    jdbc.update(
        """
        INSERT INTO traffic_daily (
          repository_id, traffic_date, views, unique_visitors, clones, unique_cloners
        ) VALUES (?, ?, 1, 1, 1, 1)
        ON CONFLICT (repository_id, traffic_date) DO UPDATE SET views = 1, unique_visitors = 1
        """,
        repositoryId,
        observeDay);
    assertThat(
            jdbc.queryForObject(
                "SELECT views FROM traffic_daily WHERE repository_id=? AND traffic_date=?",
                Integer.class,
                repositoryId,
                observeDay))
        .isEqualTo(1);
  }

  @Test
  void plantedWrongViewsReplacedByWireMockFetchedValueViaProductCallback() throws Exception {
    requests.manual(repositoryId, observeDay);
    JobRequest job =
        json.readValue(
            jdbc.queryForObject(
                """
                SELECT d.payload::text FROM collector_dispatch d
                JOIN collection_task t ON t.current_attempt_id = d.attempt_id
                WHERE t.task_type = 'TRAFFIC'
                ORDER BY t.id LIMIT 1
                """,
                String.class),
            JobRequest.class);

    int wireMockViews = fetchViewsFromWireMock(observeDay);
    assertThat(wireMockViews)
        .as("WireMock northstar pulse-board T-1 fixture")
        .isEqualTo(WIREMOCK_T_MINUS_1_VIEWS);
    githubMock.verify(
        getRequestedFor(urlPathEqualTo("/repos/northstar/pulse-board/traffic/views")));

    Snapshot snapshot =
        new Snapshot(
            Instant.now(),
            true,
            Map.of(
                Metric.STARS,
                240L,
                Metric.WATCHERS,
                24L,
                Metric.FORKS,
                20L,
                Metric.CONTRIBUTORS,
                8L),
            List.of(),
            List.of(new TrafficDay(observeDay, (long) wireMockViews, 49L, 2L, 1L)),
            List.of(),
            List.of(),
            null,
            null,
            null,
            List.of(),
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            0,
            List.of(),
            null,
            null);
    ResultDelivery delivery =
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            job.jobId(),
            job.attemptId(),
            TaskType.TRAFFIC,
            "91001",
            JobState.SUCCEEDED,
            snapshot,
            null);

    // Product delivery path (collector → backend), not a direct ingestion.apply call.
    mvc.perform(
            post("/internal/v1/collector-results")
                .header("Authorization", "Bearer " + NODE_TOKEN)
                .contentType("application/json")
                .content(json.writeValueAsString(delivery)))
        .andExpect(status().isNoContent());

    assertThat(
            jdbc.queryForObject(
                "SELECT views FROM traffic_daily WHERE repository_id=? AND traffic_date=?",
                Integer.class,
                repositoryId,
                observeDay))
        .isEqualTo(wireMockViews);

    assertThat(
            trafficRead.dailyHistory(repositoryId, "all").points().stream()
                .anyMatch(p ->
                    observeDay.equals(p.date()) && Long.valueOf(wireMockViews).equals(p.views())))
        .isTrue();

    AppUser admin = catalog.requireSynced("admin");
    AppUserPrincipal principal = new AppUserPrincipal(admin.id(), admin.displayName());
    String body =
        mvc.perform(
                get("/api/v1/repositories/" + repositoryId + "/traffic-history")
                    .param("period", "all")
                    .with(
                        org.springframework.security.test.web.servlet.request
                            .SecurityMockMvcRequestPostProcessors.authentication(
                            new org.springframework.security.authentication
                                .UsernamePasswordAuthenticationToken(
                                principal, null, SecurityAuthorities.from(admin)))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).contains("\"views\":" + wireMockViews);
  }

  private void stubPulseBoardTrafficViews(LocalDate day) {
    String body =
        """
        {
          "count": %d,
          "uniques": 49,
          "views": [
            {
              "timestamp": "%sT00:00:00Z",
              "count": %d,
              "uniques": 49
            }
          ]
        }
        """
            .formatted(WIREMOCK_T_MINUS_1_VIEWS, day, WIREMOCK_T_MINUS_1_VIEWS);
    githubMock.stubFor(
        com.github.tomakehurst.wiremock.client.WireMock.get(
                urlPathEqualTo("/repos/northstar/pulse-board/traffic/views"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(body)));
  }

  private int fetchViewsFromWireMock(LocalDate day) throws Exception {
    HttpClient client = HttpClient.newHttpClient();
    HttpResponse<String> response =
        client.send(
            HttpRequest.newBuilder()
                .uri(
                    URI.create(githubMock.baseUrl() + "/repos/northstar/pulse-board/traffic/views"))
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode root = json.readTree(response.body());
    for (JsonNode point : root.get("views")) {
      String timestamp = point.get("timestamp").asText();
      if (timestamp.startsWith(day.toString())) {
        return point.get("count").asInt();
      }
    }
    throw new AssertionError("WireMock response missing views for " + day + ": " + response.body());
  }
}
