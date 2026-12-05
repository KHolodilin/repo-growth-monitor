package com.kholodilin.repogrowth.collection.integration;

import com.kholodilin.collector.contracts.CollectorProtocol.JobAccepted;
import com.kholodilin.repogrowth.collection.integration.CollectorTransport.SendResult;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Maps collector dispatch HTTP outcomes onto typed send results. */
final class CollectorDispatchExchange {
  private CollectorDispatchExchange() {}

  static JobAccepted requireCreated(
      org.springframework.http.client.ClientHttpResponse response, JobAccepted body)
      throws java.io.IOException {
    if (response.getStatusCode().value() != HttpStatus.CREATED.value()) {
      if (response.getStatusCode().isError())
        throw new HttpClientErrorException(response.getStatusCode());
      throw new IllegalArgumentException("Expected durable 201 acceptance");
    }
    if (body == null) throw new IllegalArgumentException("Missing durable acceptance");
    return body;
  }

  static SendResult failure(RuntimeException error, Clock clock) {
    if (error instanceof RestClientResponseException response) {
      return httpFailure(response, clock);
    }
    if (error instanceof RestClientException) {
      return new SendResult.Failed(DispatchError.TRANSPORT, true, null);
    }
    if (error instanceof IllegalArgumentException) {
      return new SendResult.Failed(DispatchError.INVALID_ACCEPTANCE, false, null);
    }
    if (error instanceof IllegalStateException) {
      return new SendResult.Failed(DispatchError.UNTRUSTED_NODE, false, null);
    }
    throw error;
  }

  private static SendResult httpFailure(RestClientResponseException error, Clock clock) {
    int code = error.getStatusCode().value();
    boolean retry = code == 408 || code == 429 || code >= 500;
    return new SendResult.Failed(
        retry ? DispatchError.HTTP_RETRY : DispatchError.HTTP_REJECTED,
        retry,
        retry ? retryAfter(error, clock) : null);
  }

  private static Duration retryAfter(RestClientResponseException error, Clock clock) {
    HttpHeaders headers = error.getResponseHeaders();
    if (headers == null) {
      return null;
    }
    String header = headers.getFirst(HttpHeaders.RETRY_AFTER);
    if (header == null || header.isBlank()) {
      return null;
    }
    try {
      long seconds = Long.parseLong(header.trim());
      if (seconds < 0) {
        return null;
      }
      return Duration.ofSeconds(Math.min(seconds, 3600));
    } catch (NumberFormatException ignored) {
      return httpDateRetryAfter(header, clock);
    }
  }

  private static Duration httpDateRetryAfter(String header, Clock clock) {
    try {
      Duration until =
          Duration.between(clock.instant(), ZonedDateTime.parse(header.trim()).toInstant());
      return until.isNegative() ? Duration.ZERO : until;
    } catch (RuntimeException parse) {
      return null;
    }
  }
}
