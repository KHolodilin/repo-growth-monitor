package com.kholodilin.repogrowth.collection.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.repogrowth.collection.configuration.CollectorHttpClientConfiguration;
import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import com.kholodilin.repogrowth.collection.model.DispatchSendResult;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

@WireMockTest
class CollectorTransportTest {
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
  private final JsonMapper json = JsonMapper.builder().build();
  private CollectorTransport transport;
  private String endpoint;
  private UUID requestId;
  private UUID jobId;
  private UUID attemptId;

  @BeforeEach
  void setUp(WireMockRuntimeInfo info) {
    endpoint = info.getHttpBaseUrl();
    requestId = UUID.fromString("11111111-1111-1111-1111-111111111111");
    jobId = UUID.fromString("22222222-2222-2222-2222-222222222222");
    attemptId = UUID.fromString("33333333-3333-3333-3333-333333333333");
    transport =
        new CollectorTransport(
            settings(
                List.of(
                    new OrchestrationSettings.Node(
                        "node-a",
                        "default",
                        URI.create(endpoint),
                        true,
                        "service-token-01234567890123456789"))),
            json,
            CLOCK,
            CollectorHttpClientConfiguration.noRedirect(
                Duration.ofSeconds(2), Duration.ofSeconds(5)));
  }

  @Test
  void acceptsCreatedJobAcceptedBody() {
    UUID collectorJobId = UUID.fromString("44444444-4444-4444-4444-444444444444");
    stubFor(
        post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(
                aResponse()
                    .withStatus(201)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        """
                        {"schemaVersion":%d,"collectorJobId":"%s","jobId":"%s","attemptId":"%s","status":"ACCEPTED","acceptedAt":"2026-01-01T00:00:00Z"}
                        """
                            .formatted(VERSION, collectorJobId, jobId, attemptId))));

    var result = transport.send(claim());

    assertThat(result).isInstanceOf(DispatchSendResult.Accepted.class);
    var accepted = (DispatchSendResult.Accepted) result;
    assertThat(accepted.collectorJobId()).isEqualTo(collectorJobId);
  }

  @Test
  void badRequestJsonErrorIsHttpRejectedWithoutRetry() {
    stubFor(
        post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(
                aResponse()
                    .withStatus(400)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        """
                        {"error":"INVALID_REQUEST","message":"bad job","retry":false}
                        """)));

    var failed = (DispatchSendResult.Failed) transport.send(claim());

    assertThat(failed.error()).isEqualTo(DispatchError.HTTP_REJECTED);
    assertThat(failed.retry()).isFalse();
    assertThat(failed.retryAfter()).isNull();
  }

  @Test
  void conflictJsonErrorIsHttpRejectedWithoutRetry() {
    stubFor(
        post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(
                aResponse()
                    .withStatus(409)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        """
                        {"error":"CONFLICT","message":"duplicate","retry":false}
                        """)));

    var failed = (DispatchSendResult.Failed) transport.send(claim());

    assertThat(failed.error()).isEqualTo(DispatchError.HTTP_REJECTED);
    assertThat(failed.retry()).isFalse();
  }

  @Test
  void serviceUnavailableIsRetryable() {
    stubFor(
        post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(aResponse().withStatus(503).withBody("unavailable")));

    var failed = (DispatchSendResult.Failed) transport.send(claim());

    assertThat(failed.error()).isEqualTo(DispatchError.HTTP_RETRY);
    assertThat(failed.retry()).isTrue();
  }

  @Test
  void retryAfterSecondsIsHonoredForRetryableHttp() {
    stubFor(
        post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(
                aResponse()
                    .withStatus(503)
                    .withHeader("Retry-After", "42")
                    .withBody("unavailable")));

    var failed = (DispatchSendResult.Failed) transport.send(claim());

    assertThat(failed.error()).isEqualTo(DispatchError.HTTP_RETRY);
    assertThat(failed.retry()).isTrue();
    assertThat(failed.retryAfter()).isEqualTo(Duration.ofSeconds(42));
  }

  @Test
  void blankServiceTokenIsUntrustedWithoutHttp() {
    transport =
        new CollectorTransport(
            settings(
                List.of(
                    new OrchestrationSettings.Node(
                        "node-a", "default", URI.create(endpoint), true, " "))),
            json,
            CLOCK,
            CollectorHttpClientConfiguration.noRedirect(
                Duration.ofSeconds(2), Duration.ofSeconds(5)));

    var failed = (DispatchSendResult.Failed) transport.send(claim());

    assertThat(failed.error()).isEqualTo(DispatchError.UNTRUSTED_NODE);
    assertThat(failed.retry()).isFalse();
    verify(0, postRequestedFor(urlEqualTo("/internal/v1/jobs")));
  }

  private DispatchClaim claim() {
    JobRequest request =
        new JobRequest(
            VERSION,
            requestId,
            jobId,
            attemptId,
            TaskType.STATS,
            new RepositoryTarget("202", "owner", "repo"),
            LocalDate.of(2026, 1, 1),
            1,
            Parameters.repository(),
            "rgm-results",
            Instant.parse("2026-01-01T01:00:00Z"));
    return new DispatchClaim(
        1L,
        "worker",
        1L,
        "node-a",
        endpoint,
        json.writeValueAsString(request),
        requestId,
        jobId,
        attemptId,
        request.deadlineAt(),
        0);
  }

  private static OrchestrationSettings settings(List<OrchestrationSettings.Node> nodes) {
    return new OrchestrationSettings(
        true,
        "default",
        "rgm-results",
        Duration.ofHours(1),
        Duration.ofSeconds(30),
        Duration.ofSeconds(5),
        Duration.ofSeconds(5),
        Duration.ofSeconds(5),
        true,
        nodes,
        List.of());
  }
}
