package com.kholodilin.collector.configuration;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.springframework.context.SmartLifecycle;

/**
 * Shared poll loop for collector execution/delivery: swallow RuntimeExceptions so the next tick
 * still runs, and shut the scheduler down on stop.
 */
final class CollectorBackgroundLoop implements SmartLifecycle {
  private final String threadName;
  private final Duration pollInterval;
  private final Runnable tick;
  private final Logger log;
  private final String failureMessage;
  private final Supplier<ScheduledExecutorService> schedulers;

  private ScheduledExecutorService loop;
  private volatile boolean running;

  CollectorBackgroundLoop(
      String threadName, Duration pollInterval, Runnable tick, Logger log, String failureMessage) {
    this(threadName, pollInterval, tick, log, failureMessage, null);
  }

  /** Package-visible for deterministic tests that inject a controllable scheduler. */
  CollectorBackgroundLoop(
      String threadName,
      Duration pollInterval,
      Runnable tick,
      Logger log,
      String failureMessage,
      Supplier<ScheduledExecutorService> schedulers) {
    this.threadName = Objects.requireNonNull(threadName);
    this.pollInterval = Objects.requireNonNull(pollInterval);
    this.tick = Objects.requireNonNull(tick);
    this.log = Objects.requireNonNull(log);
    this.failureMessage = Objects.requireNonNull(failureMessage);
    this.schedulers = schedulers == null ? this::newScheduler : schedulers;
  }

  private ScheduledExecutorService newScheduler() {
    return Executors.newSingleThreadScheduledExecutor(r -> {
      Thread t = new Thread(r, threadName);
      t.setDaemon(true);
      return t;
    });
  }

  @Override
  public void start() {
    running = true;
    loop = schedulers.get();
    loop.scheduleWithFixedDelay(
        () -> {
          try {
            tick.run();
          } catch (RuntimeException error) {
            log.warn(failureMessage, error);
          }
        },
        0,
        pollInterval.toMillis(),
        TimeUnit.MILLISECONDS);
  }

  @Override
  public void stop() {
    running = false;
    if (loop != null) {
      loop.shutdownNow();
    }
  }

  @Override
  public boolean isRunning() {
    return running;
  }
}
