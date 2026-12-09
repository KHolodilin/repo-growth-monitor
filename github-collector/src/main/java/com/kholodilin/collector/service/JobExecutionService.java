package com.kholodilin.collector.service;

import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.RetrySettings;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.service.collection.AssignedTaskCollectionService;
import java.time.Clock;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * Executes one claimed assignment: heartbeat the lease, collect, and decide retry / complete / fail
 * from semantic collection errors. No HTTP status code is interpreted here.
 */
@Slf4j
public final class JobExecutionService implements AutoCloseable {
  private final JobQueue queue;
  private final AssignedTaskCollectionService collector;
  private final ExecutionSettings settings;
  private final RetrySettings githubRetry;
  private final JsonMapper json;
  private final Clock clock;
  private final ScheduledExecutorService heartbeats;

  public JobExecutionService(
      JobQueue queue,
      AssignedTaskCollectionService collector,
      ExecutionSettings settings,
      RetrySettings githubRetry,
      JsonMapper json,
      Clock clock) {
    this(queue, collector, settings, githubRetry, json, clock, defaultHeartbeats());
  }

  /** Package-visible for tests that drive heartbeats with a controllable scheduler. */
  JobExecutionService(
      JobQueue queue,
      AssignedTaskCollectionService collector,
      ExecutionSettings settings,
      RetrySettings githubRetry,
      JsonMapper json,
      Clock clock,
      ScheduledExecutorService heartbeats) {
    this.queue = queue;
    this.collector = collector;
    this.settings = settings;
    this.githubRetry = githubRetry;
    this.json = json;
    this.clock = clock;
    this.heartbeats = heartbeats;
  }

  private static ScheduledExecutorService defaultHeartbeats() {
    return Executors.newScheduledThreadPool(
        1,
        r -> {
          Thread t = new Thread(r, "collector-lease-heartbeat");
          t.setDaemon(true);
          return t;
        });
  }

  public boolean poll(String owner) {
    var pending = queue.claim(owner, settings.lease());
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
    return new JobPollExecutor(queue, collector, settings, githubRetry, json, clock)
        .execute(lease, live, heartbeat);
  }

  @Override
  public void close() {
    heartbeats.shutdownNow();
  }
}
