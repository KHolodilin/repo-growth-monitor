package com.kholodilin.repogrowth.collection.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.collection.model.DispatchError;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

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
}
