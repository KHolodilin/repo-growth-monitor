package com.kholodilin.repogrowth.collection.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.contracts.CollectorProtocol.JobAccepted;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

class CollectorDispatchExchangeTest {
  private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);

  @Test
  void mapsTransportAndAcceptanceFailures() {
    assertThat(CollectorDispatchExchange.failure(new ResourceAccessException("down"), clock))
        .isInstanceOf(CollectorTransport.SendResult.Failed.class)
        .extracting(r -> ((CollectorTransport.SendResult.Failed) r).error())
        .isEqualTo(DispatchError.TRANSPORT);
    assertThat(
            CollectorDispatchExchange.failure(
                new IllegalArgumentException("bad acceptance"), clock))
        .extracting(r -> ((CollectorTransport.SendResult.Failed) r).error())
        .isEqualTo(DispatchError.INVALID_ACCEPTANCE);
    assertThat(CollectorDispatchExchange.failure(new IllegalStateException("untrusted"), clock))
        .extracting(r -> ((CollectorTransport.SendResult.Failed) r).error())
        .isEqualTo(DispatchError.UNTRUSTED_NODE);
  }

  @Test
  void rethrowsUnknownRuntimeFailures() {
    var boom = new RuntimeException("boom");
    assertThatThrownBy(() -> CollectorDispatchExchange.failure(boom, clock)).isSameAs(boom);
  }

  @Test
  void mapsRetryableHttpFailures() {
    var headers = new HttpHeaders();
    headers.add(HttpHeaders.RETRY_AFTER, "12");
    var error =
        HttpServerErrorException.create(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
            "unavailable",
            headers,
            new byte[0],
            null);
    var failed =
        (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.error()).isEqualTo(DispatchError.HTTP_RETRY);
    assertThat(failed.retry()).isTrue();
    assertThat(failed.retryAfter().getSeconds()).isEqualTo(12);
  }

  @Test
  void requireCreatedChecksStatusBeforeDeserializingBody() throws Exception {
    var response =
        mock(
            org.springframework.web.client.RestClient.RequestHeadersSpec
                .ConvertibleClientHttpResponse.class);
    when(response.getStatusCode()).thenReturn(HttpStatusCode.valueOf(409));
    when(response.getStatusText()).thenReturn("Conflict");
    when(response.getHeaders()).thenReturn(new HttpHeaders());
    when(response.getBody()).thenReturn(java.io.InputStream.nullInputStream());

    assertThatThrownBy(() -> CollectorDispatchExchange.requireCreated(response))
        .isInstanceOf(HttpClientErrorException.class);
    verify(response, never()).bodyTo(JobAccepted.class);
  }

  @Test
  void requireCreatedMapsServerErrorsThroughHttpError() throws Exception {
    var response =
        mock(
            org.springframework.web.client.RestClient.RequestHeadersSpec
                .ConvertibleClientHttpResponse.class);
    when(response.getStatusCode()).thenReturn(HttpStatusCode.valueOf(503));
    when(response.getStatusText()).thenReturn("Unavailable");
    when(response.getHeaders()).thenReturn(new HttpHeaders());
    when(response.getBody()).thenReturn(null);

    assertThatThrownBy(() -> CollectorDispatchExchange.requireCreated(response))
        .isInstanceOf(HttpServerErrorException.class);
    verify(response, never()).bodyTo(JobAccepted.class);
  }

  @Test
  void requireCreatedRejectsNullAcceptanceBody() throws Exception {
    var response =
        mock(
            org.springframework.web.client.RestClient.RequestHeadersSpec
                .ConvertibleClientHttpResponse.class);
    when(response.getStatusCode()).thenReturn(HttpStatusCode.valueOf(201));
    when(response.bodyTo(JobAccepted.class)).thenReturn(null);

    assertThatThrownBy(() -> CollectorDispatchExchange.requireCreated(response))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Missing durable acceptance");
  }

  @Test
  void mapsRejectedHttpWithoutRetry() {
    var error =
        HttpClientErrorException.create(
            org.springframework.http.HttpStatus.BAD_REQUEST,
            "bad",
            new HttpHeaders(),
            new byte[0],
            null);
    var failed =
        (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.error()).isEqualTo(DispatchError.HTTP_REJECTED);
    assertThat(failed.retry()).isFalse();
    assertThat(failed.retryAfter()).isNull();
  }

  @Test
  void parsesHttpDateRetryAfter() {
    var headers = new HttpHeaders();
    headers.add(HttpHeaders.RETRY_AFTER, "2026-01-01T00:00:30Z");
    var error =
        HttpServerErrorException.create(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
            "unavailable",
            headers,
            new byte[0],
            null);
    var failed =
        (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.retry()).isTrue();
    assertThat(failed.retryAfter()).isEqualTo(Duration.ofSeconds(30));

    headers = new HttpHeaders();
    headers.add(HttpHeaders.RETRY_AFTER, "Thu, 01 Jan 2026 00:00:45 GMT");
    error =
        HttpServerErrorException.create(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
            "unavailable",
            headers,
            new byte[0],
            null);
    failed = (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.retryAfter()).isEqualTo(Duration.ofSeconds(45));

    headers = new HttpHeaders();
    headers.add(HttpHeaders.RETRY_AFTER, "2026-01-01T00:00:20+00:00");
    error =
        HttpServerErrorException.create(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
            "unavailable",
            headers,
            new byte[0],
            null);
    failed = (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.retryAfter()).isEqualTo(Duration.ofSeconds(20));
  }

  @Test
  void pastHttpDateRetryAfterBecomesZero() {
    var headers = new HttpHeaders();
    headers.add(HttpHeaders.RETRY_AFTER, "2025-12-31T23:59:00Z");
    var error =
        HttpServerErrorException.create(
            org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
            "slow down",
            headers,
            new byte[0],
            null);
    var failed =
        (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.retryAfter()).isEqualTo(Duration.ZERO);
  }

  @Test
  void invalidRetryAfterIsIgnored() {
    var headers = new HttpHeaders();
    headers.add(HttpHeaders.RETRY_AFTER, "not-a-date");
    var error =
        HttpServerErrorException.create(
            org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
            "slow down",
            headers,
            new byte[0],
            null);
    var failed =
        (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.error()).isEqualTo(DispatchError.HTTP_RETRY);
    assertThat(failed.retryAfter()).isNull();
  }

  @Test
  void blankAndNegativeRetryAfterAreIgnored() {
    var headers = new HttpHeaders();
    headers.add(HttpHeaders.RETRY_AFTER, " ");
    var error =
        HttpServerErrorException.create(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
            "unavailable",
            headers,
            new byte[0],
            null);
    var failed =
        (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.retryAfter()).isNull();

    headers = new HttpHeaders();
    headers.add(HttpHeaders.RETRY_AFTER, "-5");
    error =
        HttpServerErrorException.create(
            org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
            "unavailable",
            headers,
            new byte[0],
            null);
    failed = (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.retryAfter()).isNull();
  }

  @Test
  void nullResponseHeadersSkipRetryAfter() {
    RestClientResponseException error = mock(RestClientResponseException.class);
    when(error.getStatusCode()).thenReturn(HttpStatusCode.valueOf(503));
    when(error.getResponseHeaders()).thenReturn(null);

    var failed =
        (CollectorTransport.SendResult.Failed) CollectorDispatchExchange.failure(error, clock);
    assertThat(failed.error()).isEqualTo(DispatchError.HTTP_RETRY);
    assertThat(failed.retry()).isTrue();
    assertThat(failed.retryAfter()).isNull();
  }

  @Test
  void requireCreatedRejectsNonErrorNonCreatedStatus() throws Exception {
    var response =
        mock(
            org.springframework.web.client.RestClient.RequestHeadersSpec
                .ConvertibleClientHttpResponse.class);
    when(response.getStatusCode()).thenReturn(HttpStatusCode.valueOf(200));

    assertThatThrownBy(() -> CollectorDispatchExchange.requireCreated(response))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Expected durable 201");
    verify(response, never()).bodyTo(JobAccepted.class);
  }
}
