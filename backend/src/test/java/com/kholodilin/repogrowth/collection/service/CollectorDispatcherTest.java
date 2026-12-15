package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.integration.CollectorDispatchTransport;
import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import com.kholodilin.repogrowth.collection.model.DispatchSendResult;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.repository.DispatchRepository;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CollectorDispatcherTest {
  private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
  private static final UUID REQUEST = UUID.randomUUID();
  private static final UUID JOB = UUID.randomUUID();
  private static final UUID ATTEMPT = UUID.randomUUID();

  private DispatchRepository repository;
  private CollectorDispatchTransport transport;
  private CollectorDispatcher dispatcher;

  @BeforeEach
  void setUp() {
    repository = mock(DispatchRepository.class);
    transport = mock(CollectorDispatchTransport.class);
    OrchestrationSettings settings =
        new OrchestrationSettings(
            true,
            "default",
            "rgm-results",
            Duration.ofHours(1),
            Duration.ofSeconds(30),
            Duration.ofSeconds(5),
            Duration.ofSeconds(2),
            Duration.ofSeconds(5),
            true,
            List.of(
                new OrchestrationSettings.Node(
                    "node-a",
                    "default",
                    URI.create("http://collector-a"),
                    true,
                    "service-token-01234567890123456789")),
            List.of());
    dispatcher =
        new CollectorDispatcher(repository, transport, settings, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void retryAfterDominatesAndDoesNotUseSendCountBackoff() {
    DispatchClaim claim = claim(8);
    Duration delay = dispatcher.retryDelay(claim, Duration.ofSeconds(30));
    assertThat(delay).isEqualTo(Duration.ofSeconds(30));

    Duration capped = dispatcher.retryDelay(claim, Duration.ofMinutes(10));
    assertThat(capped).isEqualTo(Duration.ofMinutes(5));
  }

  @Test
  void withoutRetryAfterUsesExponentialBackoffFromSendCount() {
    assertThat(dispatcher.retryDelay(claim(1), null)).isEqualTo(Duration.ofSeconds(5));
    assertThat(dispatcher.retryDelay(claim(2), null)).isEqualTo(Duration.ofSeconds(10));
    assertThat(dispatcher.retryDelay(claim(3), null)).isEqualTo(Duration.ofSeconds(20));
  }

  @Test
  void capacityHttpRetryPreservesSendBudgetAndKeepsEnvelope() {
    DispatchClaim claim = claim(4);
    when(repository.claim(anyString(), any())).thenReturn(Optional.of(claim));
    when(transport.send(claim))
        .thenReturn(
            new DispatchSendResult.Failed(DispatchError.HTTP_RETRY, true, Duration.ofSeconds(30)));
    when(repository.failed(eq(claim), eq(DispatchError.HTTP_RETRY), eq(true), any(), eq(true)))
        .thenReturn(true);

    assertThat(dispatcher.dispatchOne()).isTrue();

    ArgumentCaptor<Duration> delay = ArgumentCaptor.forClass(Duration.class);
    verify(repository)
        .failed(eq(claim), eq(DispatchError.HTTP_RETRY), eq(true), delay.capture(), eq(true));
    assertThat(delay.getValue()).isEqualTo(Duration.ofSeconds(30));
    verify(repository, never()).acknowledge(any(), any());
    assertThat(claim.attemptId()).isEqualTo(ATTEMPT);
    assertThat(claim.requestJson()).isEqualTo("{}");
  }

  private static DispatchClaim claim(int sendCount) {
    return new DispatchClaim(
        1L,
        "dispatch-owner",
        1L,
        "node-a",
        "http://collector-a",
        "{}",
        REQUEST,
        JOB,
        ATTEMPT,
        NOW.plus(Duration.ofHours(1)),
        sendCount);
  }
}
