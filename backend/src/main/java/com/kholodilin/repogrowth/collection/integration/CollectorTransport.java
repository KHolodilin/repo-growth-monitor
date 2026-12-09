package com.kholodilin.repogrowth.collection.integration;

import com.kholodilin.collector.contracts.CollectorHttpHeaders;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import com.kholodilin.repogrowth.collection.model.DispatchSendResult;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.util.CollectorDispatchExchange;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import tools.jackson.databind.json.JsonMapper;

/**
 * HTTP client for collector job dispatch. Translates transport failures into typed outcomes so
 * {@code collection.service} never depends on RestClient / HttpStatus. Deserializes opaque claim
 * JSON into {@link JobRequest} at the integration boundary.
 */
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "rgm.orchestration.enabled", havingValue = "true")
public class CollectorTransport {
  private final OrchestrationSettings settings;
  private final JsonMapper json;
  private final Clock clock;
  private volatile RestClient client;

  static RestClient restClient(OrchestrationSettings settings) {
    var factory =
        new SimpleClientHttpRequestFactory() {
          @Override
          protected void prepareConnection(java.net.HttpURLConnection connection, String method)
              throws java.io.IOException {
            super.prepareConnection(connection, method);
            connection.setInstanceFollowRedirects(false);
          }
        };
    factory.setConnectTimeout(settings.connectTimeout());
    factory.setReadTimeout(settings.readTimeout());
    return RestClient.builder().requestFactory(factory).build();
  }

  private RestClient client() {
    RestClient local = client;
    if (local != null) {
      return local;
    }
    synchronized (this) {
      if (client == null) {
        client = restClient(settings);
      }
      return client;
    }
  }

  public DispatchSendResult send(DispatchClaim claim) {
    try {
      var node = settings.trusted(claim.nodeKey(), claim.endpoint());
      if (node.serviceToken() == null || node.serviceToken().isBlank())
        return new DispatchSendResult.Failed(DispatchError.UNTRUSTED_NODE, false, null);
      JobRequest request = json.readValue(claim.requestJson(), JobRequest.class);
      JobAccepted accepted =
          client()
              .post()
              .uri(claim.endpoint() + "/internal/v1/jobs")
              .headers(h -> h.setBearerAuth(node.serviceToken()))
              .header(CollectorHttpHeaders.IDEMPOTENCY_KEY, claim.attemptId().toString())
              .contentType(MediaType.APPLICATION_JSON)
              .body(request)
              .exchange((req, response) -> CollectorDispatchExchange.requireCreated(response));
      return new DispatchSendResult.Accepted(
          accepted.jobId(), accepted.attemptId(), accepted.collectorJobId(), accepted.acceptedAt());
    } catch (RuntimeException error) {
      return CollectorDispatchExchange.failure(error, clock);
    }
  }
}
