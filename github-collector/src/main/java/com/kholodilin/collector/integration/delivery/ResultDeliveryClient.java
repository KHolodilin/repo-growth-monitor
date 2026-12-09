package com.kholodilin.collector.integration.delivery;

import com.kholodilin.collector.configuration.CollectorRestClientConfiguration;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.DeliveryOutcome;
import com.kholodilin.collector.model.DeliverySettings;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * HTTP POST of one immutable terminal result to a trusted RGM destination. Redirects are never
 * followed; the service credential is sent only to the configured endpoint. Transport details stay
 * here: callers receive a {@link DeliveryOutcome}.
 */
@Component
@Slf4j
@ConditionalOnProperty(
    name = {
      "collector.delivery.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class ResultDeliveryClient {
  private final DeliverySettings delivery;
  private final CredentialSettings credentials;
  private final RestClient client;

  public ResultDeliveryClient(
      DeliverySettings delivery,
      CredentialSettings credentials,
      @Qualifier(CollectorRestClientConfiguration.CREDENTIAL_REST_CLIENT) RestClient client) {
    this.delivery = Objects.requireNonNull(delivery, "delivery");
    this.credentials = Objects.requireNonNull(credentials, "credentials");
    this.client = Objects.requireNonNull(client, "client");
  }

  public DeliveryOutcome deliver(String origin, String destinationRef, String payload) {
    var destination =
        delivery.destinations().stream()
            .filter(d -> d.origin().equals(origin) && d.ref().equals(destinationRef))
            .findFirst();
    var authority =
        credentials.origins().stream().filter(o -> o.origin().equals(origin)).findFirst();
    if (destination.isEmpty() || authority.isEmpty()) {
      log.error(
          "Delivery destination unavailable: unknown destination/origin ref={} origin={}",
          destinationRef,
          origin);
      return DeliveryOutcome.DESTINATION_UNAVAILABLE;
    }
    log.info("Delivery HTTP start ref={} origin={}", destinationRef, origin);
    try {
      int response =
          client
              .post()
              .uri(destination.get().endpoint())
              .headers(h -> h.setBearerAuth(authority.get().serviceToken()))
              .contentType(MediaType.APPLICATION_JSON)
              .body(payload)
              .exchange((request, result) -> result.getStatusCode().value());
      return outcome(response, destinationRef);
    } catch (RuntimeException error) {
      log.error("Delivery transport failure ref={} origin={}", destinationRef, origin, error);
      return DeliveryOutcome.RETRYABLE;
    }
  }

  static DeliveryOutcome outcome(int status, String destinationRef) {
    if (status == HttpStatus.NO_CONTENT.value()) {
      log.info("Delivered result to RGM ref={} status={}", destinationRef, status);
      return DeliveryOutcome.DELIVERED;
    }
    // Preserve status >= 500 (includes codes above 599), not only the 5xx class.
    if (status == HttpStatus.REQUEST_TIMEOUT.value()
        || status == HttpStatus.TOO_MANY_REQUESTS.value()
        || status >= HttpStatus.INTERNAL_SERVER_ERROR.value()) {
      log.info("Delivery retryable HTTP {} ref={}", status, destinationRef);
      return DeliveryOutcome.RETRYABLE;
    }
    log.error("Delivery rejected HTTP {} ref={}", status, destinationRef);
    return DeliveryOutcome.REJECTED;
  }
}
