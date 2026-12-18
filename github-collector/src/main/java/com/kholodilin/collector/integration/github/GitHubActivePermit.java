package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/** Mutable observation state for one in-flight shared permit. */
final class GitHubActivePermit implements CredentialedGitHubRequest.Permit {
  private final UUID id;
  private final CredentialedGitHubRequest.Permit local;
  private final AtomicBoolean closed = new AtomicBoolean();
  private final BiConsumer<UUID, GitHubActivePermit> reporter;
  private final Runnable clear;
  int status;
  Long remaining;
  Long cost;
  Instant reset, retry;

  GitHubActivePermit(
      UUID id,
      CredentialedGitHubRequest.Permit local,
      BiConsumer<UUID, GitHubActivePermit> reporter,
      Runnable clear) {
    this.id = id;
    this.local = local;
    this.reporter = reporter;
    this.clear = clear;
  }

  @Override
  public void close() {
    if (!closed.compareAndSet(false, true)) {
      return;
    }
    try {
      reporter.accept(id, this);
    } finally {
      clear.run();
      local.close();
    }
  }
}
