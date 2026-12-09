package com.kholodilin.repogrowth.collection.integration;

import com.kholodilin.repogrowth.collection.model.DispatchSendResult;
import com.kholodilin.collector.contracts.CollectorProtocol.JobAccepted;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Maps collector dispatch HTTP outcomes onto typed send results. */
public final class CollectorDispatchExchange {
  private CollectorDispatchExchange() {}

  public static JobAccepted requireCreated(
      org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse
          response)
      throws java.io.IOException {
    // Status must be checked before deserializing a success body so 400/409 JSON errors
    // classify as HTTP_REJECTED instead of a transport/parse failure with retry.
    if (response.getStatusCode().value() != HttpStatus.CREATED.value()) {
      if (response.getStatusCode().isError()) {
        throw httpError(response);
      }
      throw new IllegalArgumentException("Expected durable 201 acceptance");
    }
    JobAccepted body = response.bodyTo(JobAccepted.class);
    if (body == null) throw new IllegalArgumentException("Missing durable acceptance");
    return body;
  }

  private static RestClientResponseException httpError(
      org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse
          response)
      throws java.io.IOException {
    var stream = response.getBody();
    byte[] body = stream == null ? new byte[0] : stream.readAllBytes();
    HttpHeaders headers = response.getHeaders();
    String statusText = response.getStatusText();
    if (response.getStatusCode().is4xxClientError()) {
      return HttpClientErrorException.create(
          response.getStatusCode(), statusText, headers, body, null);
    }
    return HttpServerErrorException.create(
        response.getStatusCode(), statusText, headers, body, null);
  }

  public static DispatchSendResult failure(RuntimeException error, Clock clock) {
    if (error instanceof RestClientResponseException response) {
      return httpFailure(response, clock);
    }
    if (error instanceof RestClientException) {
      return new DispatchSendResult.Failed(DispatchError.TRANSPORT, true, null);
    }
    if (error instanceof IllegalArgumentException) {
      return new DispatchSendResult.Failed(DispatchError.INVALID_ACCEPTANCE, false, null);
    }
    if (error instanceof IllegalStateException) {
      return new DispatchSendResult.Failed(DispatchError.UNTRUSTED_NODE, false, null);
    }
    throw error;
  }

  private static DispatchSendResult httpFailure(RestClientResponseException error, Clock clock) {
    int code = error.getStatusCode().value();
    boolean retry = code == 408 || code == 429 || code >= 500;
    return new DispatchSendResult.Failed(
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
      Instant when = parseRetryAfterInstant(header.trim());
      Duration until = Duration.between(clock.instant(), when);
      return until.isNegative() ? Duration.ZERO : until;
    } catch (RuntimeException parse) {
      return null;
    }
  }

  private static Instant parseRetryAfterInstant(String header) {
    try {
      return Instant.parse(header);
    } catch (RuntimeException ignored) {
      try {
        return ZonedDateTime.parse(header).toInstant();
      } catch (RuntimeException ignoredAgain) {
        return ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
      }
    }
  }
}
