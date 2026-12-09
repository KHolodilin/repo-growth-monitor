package com.kholodilin.collector.service;

import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.repository.JobQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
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
  private final JobQueue queue;
  private final ExecutionSettings settings;
  private final JobPollExecutor polls;
  private final ScheduledExecutorService heartbeats;

  @Autowired
  public JobExecutionService(
      JobQueue queue, ExecutionSettings settings, JobPollExecutor polls) {
    this(queue, settings, polls, defaultHeartbeats());
  }

  /** Package-visible for tests that drive heartbeats with a controllable scheduler. */
  JobExecutionService(
      JobQueue queue,
      ExecutionSettings settings,
      JobPollExecutor polls,
      ScheduledExecutorService heartbeats) {
    this.queue = queue;
    this.settings = settings;
    this.polls = polls;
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
    return polls.execute(lease, live, heartbeat);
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
