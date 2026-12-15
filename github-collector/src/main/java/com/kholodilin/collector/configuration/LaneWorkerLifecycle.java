package com.kholodilin.collector.configuration;

import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.WorkQueue;
import com.kholodilin.collector.model.WorkerPoolSettings;
import com.kholodilin.collector.service.JobExecutionService;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.springframework.context.SmartLifecycle;

/** Owns one {@link CollectorBackgroundLoop} per configured lane worker. */
final class LaneWorkerLifecycle implements SmartLifecycle {
  private final List<CollectorBackgroundLoop> loops = new ArrayList<>();
  private volatile boolean running;

  LaneWorkerLifecycle(JobExecutionService executor, ExecutionSettings settings, Logger log) {
    WorkerPoolSettings pools = settings.workerPools();
    for (WorkQueue queue : WorkQueue.values()) {
      int workers = pools.workers(queue);
      for (int i = 0; i < workers; i++) {
        String owner = "collector-" + queue.name().toLowerCase() + "-" + (i + 1);
        loops.add(
            new CollectorBackgroundLoop(
                owner,
                settings.pollInterval(),
                () -> executor.poll(owner, queue),
                log,
                "Collector " + queue + " loop failed; continuing"));
      }
    }
  }

  @Override
  public void start() {
    running = true;
    for (CollectorBackgroundLoop loop : loops) {
      loop.start();
    }
  }

  @Override
  public void stop() {
    running = false;
    for (CollectorBackgroundLoop loop : loops) {
      loop.stop();
    }
  }

  @Override
  public boolean isRunning() {
    return running;
  }
}
