package com.kholodilin.collector.service;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.ErrorCode;
import com.kholodilin.collector.contracts.CollectorProtocol.Failure;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.logging.CollectorMdc;
import com.kholodilin.collector.model.BindingMissingException;
import com.kholodilin.collector.model.CollectionContext;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubAuthenticationFailedException;
import com.kholodilin.collector.model.GitHubNotFoundException;
import com.kholodilin.collector.model.GitHubPermissionDeniedException;
import com.kholodilin.collector.model.GitHubRateLimitedException;
import com.kholodilin.collector.model.GitHubResponseTooLargeException;
import com.kholodilin.collector.model.LocalJobState;
import com.kholodilin.collector.model.PayloadTooLarge;
import com.kholodilin.collector.model.QuotaIdentityUnclassifiedException;
import com.kholodilin.collector.model.RetrySettings;
import com.kholodilin.collector.repository.JobQueue;
import com.kholodilin.collector.service.collection.AssignedTaskCollectionService;
import com.kholodilin.collector.util.RetryBackoff;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Runs one claimed assignment through collect / retry / complete. */
@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class JobPollExecutor {
  private final JobQueue queue;
  private final AssignedTaskCollectionService collector;
  private final ObservationCheckpoint checkpoints;
  private final ExecutionSettings settings;
  private final RetrySettings githubRetry;
  private final JsonMapper json;
  private final Clock clock;

  public boolean execute(JobQueue.Lease lease, AtomicBoolean live, ScheduledFuture<?> heartbeat) {
    JobRequest job = parse(lease, heartbeat);
    if (job == null) {
      return true;
    }
    CollectorMdc.bindAttempt(job.attemptId().toString());
    CollectorMdc.bindJob(job.jobId().toString(), job.type().name());
    try {
      return collect(lease, job, live);
    } finally {
      heartbeat.cancel(false);
      CollectorMdc.clear();
    }
  }

  private JobRequest parse(JobQueue.Lease lease, ScheduledFuture<?> heartbeat) {
    try {
      return json.readValue(lease.payload(), JobRequest.class);
    } catch (RuntimeException invalid) {
      log.error(
          "Invalid job payload on claim publicId={} origin={}; deferring retry",
          lease.publicId(),
          lease.origin(),
          invalid);
      queue.retry(lease, clock.instant().plusSeconds(60), true);
      heartbeat.cancel(false);
      return null;
    }
  }

  private boolean collect(JobQueue.Lease lease, JobRequest job, AtomicBoolean live) {
    log.info("Collect start type={} repository={}", job.type(), repositoryGithubId(job));
    try {
      // Deadline finish stays inside technical-error handling so queue.complete failures
      // take the bounded retry/backoff path instead of escaping the poll loop.
      if (!job.deadlineAt().isAfter(clock.instant())) {
        finish(
            lease,
            job,
            new Failure(ErrorCode.DEADLINE_EXCEEDED, false, "Assignment deadline exceeded", null),
            live);
        return true;
      }
      Snapshot snapshot =
          collector.collect(
              new CollectionContext(lease.origin(), lease.id(), () -> queue.markProgress(lease)),
              job);
      if (!live.get()) {
        log.info("Collect aborted after lease loss type={}", job.type());
        return true;
      }
      succeed(lease, job, snapshot);
    } catch (RuntimeException failure) {
      handleFailure(lease, job, live, failure);
    }
    return true;
  }

  private void succeed(JobQueue.Lease lease, JobRequest job, Snapshot snapshot) {
    var delivery =
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            lease.publicId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            repositoryGithubId(job),
            JobState.SUCCEEDED,
            snapshot,
            null);
    String payload = json.writeValueAsString(delivery);
    if (payload.getBytes(StandardCharsets.UTF_8).length > settings.maximumPayloadBytes()) {
      throw new PayloadTooLarge();
    }
    queue.complete(
        lease, LocalJobState.SUCCEEDED, delivery.resultId(), delivery.eventId(), payload);
    checkpoints.release(new CollectionContext(lease.origin(), lease.id()));
    log.info("Collect succeeded type={} repository={}", job.type(), repositoryGithubId(job));
  }

  private void handleFailure(
      JobQueue.Lease lease, JobRequest job, AtomicBoolean live, RuntimeException failure) {
    if (handleSoftDefer(lease, job, live, failure)) {
      return;
    }
    if (failure instanceof GitHubResponseTooLargeException) {
      finish(
          lease,
          job,
          new Failure(
              ErrorCode.INVALID_REQUEST,
              false,
              "Source response exceeds payload limit; narrow the assignment",
              null),
          live);
      return;
    }
    if (failure instanceof GitHubAuthenticationFailedException) {
      reject(lease, job, ErrorCode.AUTHENTICATION_FAILED, live);
      return;
    }
    if (failure instanceof GitHubNotFoundException) {
      reject(lease, job, ErrorCode.SOURCE_NOT_FOUND, live);
      return;
    }
    if (failure instanceof GitHubPermissionDeniedException) {
      reject(lease, job, ErrorCode.PERMISSION_DENIED, live);
      return;
    }
    if (failure instanceof BindingMissingException) {
      log.warn(
          "Collect cancelled, binding number is missing type={} repository={} publicId={} jobId={} attemptId={}",
          job.type(),
          repositoryGithubId(job),
          lease.publicId(),
          job.jobId(),
          job.attemptId());
      cancelMissingBinding(lease, job, live);
      return;
    }
    if (failure instanceof PayloadTooLarge) {
      finish(
          lease,
          job,
          new Failure(
              ErrorCode.INVALID_REQUEST,
              false,
              "Collection exceeds payload/page limits; narrow or split the assigned work",
              null),
          live);
      return;
    }
    log.error(
        "Technical collect failure type={} repository={} publicId={} jobId={} attemptId={}",
        job.type(),
        repositoryGithubId(job),
        lease.publicId(),
        job.jobId(),
        job.attemptId(),
        failure);
    retryOrFail(lease, job, live);
  }

  private static String repositoryGithubId(JobRequest job) {
    return job.repository() == null ? null : job.repository().githubId();
  }

  private Instant later(Instant value) {
    Instant now = clock.instant();
    return value.isAfter(now) ? value : now.plusSeconds(1);
  }

  private void reject(JobQueue.Lease lease, JobRequest job, ErrorCode code, AtomicBoolean live) {
    log.error(
        "Collect rejected by GitHub type={} repository={} publicId={} jobId={} code={}",
        job.type(),
        repositoryGithubId(job),
        lease.publicId(),
        job.jobId(),
        code);
    finish(
        lease,
        job,
        new Failure(code, false, "GitHub rejected the assigned collection", null),
        live);
  }

  private void retryOrFail(JobQueue.Lease lease, JobRequest job, AtomicBoolean live) {
    if (!live.get()) {
      return;
    }
    int failures = lease.failures() + 1;
    if (failures >= Math.min(settings.maximumFailures(), githubRetry.maxAttempts())) {
      finish(
          lease,
          job,
          new Failure(
              ErrorCode.SOURCE_UNAVAILABLE, false, "Collection failed after bounded retries", null),
          live);
      return;
    }
    Duration wait =
        RetryBackoff.delay(
            lease.failures(),
            githubRetry.initialDelay(),
            githubRetry.maxDelay(),
            githubRetry.multiplier(),
            githubRetry.jitter());
    log.info("Collect technical retry failures={} delay={}", failures, wait);
    queue.retry(lease, clock.instant().plus(wait), true);
  }

  private void cancelMissingBinding(JobQueue.Lease lease, JobRequest job, AtomicBoolean live) {
    if (!live.get()) {
      return;
    }
    var delivery =
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            lease.publicId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            repositoryGithubId(job),
            JobState.CANCELLED,
            null,
            new Failure(
                ErrorCode.PERMISSION_DENIED,
                false,
                "Collection cancelled: binding number is missing",
                null));
    queue.complete(
        lease,
        LocalJobState.CANCELLED,
        delivery.resultId(),
        delivery.eventId(),
        json.writeValueAsString(delivery));
    checkpoints.release(new CollectionContext(lease.origin(), lease.id()));
  }

  /** Rate-limit / unclassified / credential soft-defer paths. Returns true when handled. */
  private boolean handleSoftDefer(
      JobQueue.Lease lease, JobRequest job, AtomicBoolean live, RuntimeException failure) {
    if (failure instanceof GitHubRateLimitedException limited) {
      Instant when = later(limited.retryAt());
      log.info("GitHub rate-limit/defer retryAt={}", when);
      queue.retry(lease, when, false);
      return true;
    }
    if (failure instanceof QuotaIdentityUnclassifiedException unclassified) {
      handleQuotaIdentityUnclassified(lease, job, unclassified);
      return true;
    }
    if (failure instanceof CredentialUnavailableException unavailable) {
      handleCredentialUnavailable(lease, job, live, unavailable);
      return true;
    }
    return false;
  }

  /**
   * Token is present but still {@code github:unclassified}; ordinary jobs soft-defer until vault
   * classification promotes the identity. Not a missing credential.
   */
  private void handleQuotaIdentityUnclassified(
      JobQueue.Lease lease, JobRequest job, QuotaIdentityUnclassifiedException unclassified) {
    Instant when = clock.instant().plusSeconds(30);
    log.info(
        "Quota identity unclassified defer code={} credentialRef={} jobType={} retryAt={}",
        unclassified.code(),
        unclassified.credentialRef(),
        unclassified.jobType(),
        when);
    log.debug(
        "Quota identity unclassified defer code={} reason={} attemptId={} jobId={} retryAt={}",
        unclassified.code(),
        unclassified.getMessage(),
        job.attemptId(),
        job.jobId(),
        when);
    queue.retry(lease, when, false);
  }

  /**
   * Access checks must not linger PENDING forever when the PAT cannot be charged; finish as
   * unavailable so the product can show a terminal diagnostic (E05 / owner cabinet). Ordinary jobs
   * keep the bounded deferral.
   */
  private void handleCredentialUnavailable(
      JobQueue.Lease lease,
      JobRequest job,
      AtomicBoolean live,
      CredentialUnavailableException unavailable) {
    if (job.type() == CollectorProtocol.TaskType.CHECK_GITHUB_ACCESS) {
      log.info(
          "Access check credential unavailable code={} — finishing as SOURCE_UNAVAILABLE",
          unavailable.code());
      finish(
          lease,
          job,
          new Failure(
              ErrorCode.SOURCE_UNAVAILABLE,
              false,
              "Credential is unavailable for the access check.",
              null),
          live);
      return;
    }
    Instant when = clock.instant().plusSeconds(30);
    log.info("Credential unavailable defer code={} retryAt={}", unavailable.code(), when);
    log.debug(
        "Credential unavailable defer code={} reason={} attemptId={} jobId={} retryAt={}",
        unavailable.code(),
        unavailable.getMessage(),
        job.attemptId(),
        job.jobId(),
        when);
    queue.retry(lease, when, false);
  }

  private void finish(JobQueue.Lease lease, JobRequest job, Failure failure, AtomicBoolean live) {
    if (!live.get()) {
      return;
    }
    log.error(
        "Collect failed type={} repository={} publicId={} jobId={} attemptId={} code={} message={}",
        job.type(),
        repositoryGithubId(job),
        lease.publicId(),
        job.jobId(),
        job.attemptId(),
        failure.code(),
        failure.message());
    var delivery =
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            lease.publicId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            repositoryGithubId(job),
            JobState.FAILED,
            null,
            failure);
    queue.complete(
        lease,
        LocalJobState.FAILED,
        delivery.resultId(),
        delivery.eventId(),
        json.writeValueAsString(delivery));
    checkpoints.release(new CollectionContext(lease.origin(), lease.id()));
  }
}
