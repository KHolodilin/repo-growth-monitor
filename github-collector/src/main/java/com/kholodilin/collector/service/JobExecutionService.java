package com.kholodilin.collector.service;

import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.WorkQueue;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.util.WorkQueueContext;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * Executes one claimed assignment: heartbeat the lease, collect, and decide retry / complete / fail
 * from semantic collection errors. No HTTP status code is interpreted here.
 */
@Service
@Slf4j
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class JobExecutionService implements AutoCloseable, DisposableBean {
  public static final String HEARTBEAT_SCHEDULER = "collectorLeaseHeartbeats";

  private final JobQueue queue;
  private final ExecutionSettings settings;
  private final JobPollExecutor polls;
  private final ScheduledExecutorService heartbeats;

  public JobExecutionService(
      JobQueue queue,
      ExecutionSettings settings,
      JobPollExecutor polls,
      @Qualifier(HEARTBEAT_SCHEDULER) ScheduledExecutorService heartbeats) {
    this.queue = Objects.requireNonNull(queue, "queue");
    this.settings = Objects.requireNonNull(settings, "settings");
    this.polls = Objects.requireNonNull(polls, "polls");
    this.heartbeats = Objects.requireNonNull(heartbeats, "heartbeats");
  }

  /** Legacy any-lane poll used by single-loop tests. */
  public boolean poll(String owner) {
    return poll(owner, null);
  }

  /** Claims and executes one job from {@code lane}; {@code null} lane claims any due job. */
  public boolean poll(String owner, WorkQueue lane) {
    var pending =
        lane == null
            ? queue.claim(owner, settings.lease())
            : queue.claim(owner, settings.lease(), lane);
    if (pending.isEmpty()) {
      return false;
    }
    var lease = pending.get();
    AtomicBoolean live = new AtomicBoolean(true);
    var heartbeat =
        heartbeats.scheduleWithFixedDelay(
            () -> {
              try {
                if (!queue.renew(lease, settings.lease())) {
                  live.set(false);
                }
              } catch (RuntimeException e) {
                log.error(
                    "Lease heartbeat failed publicId={} generation={} origin={}",
                    lease.publicId(),
                    lease.generation(),
                    lease.origin(),
                    e);
                live.set(false);
              }
            },
            settings.lease().toMillis() / 3,
            settings.lease().toMillis() / 3,
            TimeUnit.MILLISECONDS);
    WorkQueueContext.set(lane);
    try {
      return polls.execute(lease, live, heartbeat);
    } finally {
      WorkQueueContext.clear();
    }
  }

  @Override
  public void close() {
    heartbeats.shutdownNow();
  }

  @Override
  public void destroy() {
    close();
  }
}
