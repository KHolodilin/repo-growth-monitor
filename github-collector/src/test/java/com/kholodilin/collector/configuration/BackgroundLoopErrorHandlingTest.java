package com.kholodilin.collector.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.collector.model.DeliverySettings;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.RetrySettings;
import com.kholodilin.collector.service.JobExecutionService;
import com.kholodilin.collector.service.ResultDeliveryService;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Production execution/delivery loops must swallow poll failures and shut the scheduler down on
 * stop — driven against the real {@link CollectorBackgroundLoop}, not a copied try/catch.
 */
class BackgroundLoopErrorHandlingTest {

  @Test
  void executionPollFailureDoesNotStopSubsequentPollAndCleansUpOnStop() {
    JobExecutionService executor = mock(JobExecutionService.class);
    AtomicInteger calls = new AtomicInteger();
    when(executor.poll("collector-executor"))
        .thenAnswer(invocation -> {
          if (calls.getAndIncrement() == 0) {
            throw new IllegalStateException("boom");
          }
          return false;
        });

    AtomicReference<Runnable> scheduled = new AtomicReference<>();
    ScheduledExecutorService scheduler = controllableScheduler(scheduled);
    ExecutionSettings settings =
        new ExecutionSettings(
            URI.create("https://api.github.com"),
            Duration.ofMinutes(1),
            Duration.ofMillis(50),
            Duration.ofSeconds(10),
            5,
            5,
            1024);

    SmartLifecycle loop =
        new CollectorBackgroundLoop(
            "collector-assigned-execution",
            settings.pollInterval(),
            () -> executor.poll("collector-executor"),
            LoggerFactory.getLogger(CollectorExecutionConfiguration.class),
            "Collector execution loop failed; continuing",
            () -> scheduler);

    assertThat(loop.isRunning()).isFalse();
    loop.start();
    assertThat(loop.isRunning()).isTrue();
    assertThat(scheduled.get()).isNotNull();

    scheduled.get().run();
    scheduled.get().run();
    verify(executor, times(2)).poll("collector-executor");
    assertThat(calls.get()).isEqualTo(2);

    loop.stop();
    assertThat(loop.isRunning()).isFalse();
    verify(scheduler).shutdownNow();
  }

  @Test
  void deliveryPollFailureDoesNotStopSubsequentPollAndCleansUpOnStop() {
    ResultDeliveryService service = mock(ResultDeliveryService.class);
    AtomicInteger calls = new AtomicInteger();
    when(service.poll("collector-delivery"))
        .thenAnswer(invocation -> {
          if (calls.getAndIncrement() == 0) {
            throw new IllegalStateException("boom");
          }
          return false;
        });

    AtomicReference<Runnable> scheduled = new AtomicReference<>();
    ScheduledExecutorService scheduler = controllableScheduler(scheduled);
    DeliverySettings delivery =
        new DeliverySettings(
            Duration.ofSeconds(60),
            Duration.ofMillis(50),
            new RetrySettings(1, Duration.ofSeconds(1), Duration.ofSeconds(1), 1, 0),
            List.of());

    // Same type/wiring as CollectorDeliveryConfiguration.collectorDeliveryLoop.
    SmartLifecycle loop =
        new CollectorBackgroundLoop(
            "collector-result-delivery",
            delivery.pollInterval(),
            () -> service.poll("collector-delivery"),
            LoggerFactory.getLogger(CollectorDeliveryConfiguration.class),
            "Collector delivery loop failed; continuing",
            () -> scheduler);

    assertThat(loop.isRunning()).isFalse();
    loop.start();
    assertThat(loop.isRunning()).isTrue();

    scheduled.get().run();
    scheduled.get().run();
    verify(service, times(2)).poll("collector-delivery");
    assertThat(calls.get()).isEqualTo(2);

    loop.stop();
    assertThat(loop.isRunning()).isFalse();
    verify(scheduler).shutdownNow();
  }

  @Test
  void configurationBeanFactoriesReturnRunnableLoops() {
    JobExecutionService executor = mock(JobExecutionService.class);
    ResultDeliveryService delivery = mock(ResultDeliveryService.class);
    ExecutionSettings executionSettings =
        new ExecutionSettings(
            URI.create("https://api.github.com"),
            Duration.ofMinutes(1),
            Duration.ofHours(1),
            Duration.ofSeconds(10),
            5,
            5,
            1024);
    DeliverySettings deliverySettings =
        new DeliverySettings(
            Duration.ofSeconds(60),
            Duration.ofHours(1),
            new RetrySettings(1, Duration.ofSeconds(1), Duration.ofSeconds(1), 1, 0),
            List.of());

    SmartLifecycle execution =
        new CollectorExecutionConfiguration().collectorExecutionLoop(executor, executionSettings);
    SmartLifecycle deliveryLoop =
        new CollectorDeliveryConfiguration().collectorDeliveryLoop(delivery, deliverySettings);

    assertThat(execution).isInstanceOf(CollectorBackgroundLoop.class);
    assertThat(deliveryLoop).isInstanceOf(CollectorBackgroundLoop.class);
    assertThat(execution.isRunning()).isFalse();
    assertThat(deliveryLoop.isRunning()).isFalse();

    execution.start();
    deliveryLoop.start();
    assertThat(execution.isRunning()).isTrue();
    assertThat(deliveryLoop.isRunning()).isTrue();
    execution.stop();
    deliveryLoop.stop();
    assertThat(execution.isRunning()).isFalse();
    assertThat(deliveryLoop.isRunning()).isFalse();
  }

  @SuppressWarnings("unchecked")
  private static ScheduledExecutorService controllableScheduler(
      AtomicReference<Runnable> scheduled) {
    ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    when(scheduler.scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(), any()))
        .thenAnswer(invocation -> {
          scheduled.set(invocation.getArgument(0));
          return mock(ScheduledFuture.class);
        });
    when(scheduler.shutdownNow()).thenReturn(List.of());
    return scheduler;
  }
}
