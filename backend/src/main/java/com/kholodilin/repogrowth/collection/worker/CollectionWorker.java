package com.kholodilin.repogrowth.collection.worker;

import com.kholodilin.repogrowth.collection.collector.CollectionContext;
import com.kholodilin.repogrowth.collection.collector.CollectorRegistry;
import com.kholodilin.repogrowth.collection.domain.CollectionJob;
import com.kholodilin.repogrowth.collection.domain.CollectionJobStatus;
import com.kholodilin.repogrowth.collection.domain.CollectionJobType;
import com.kholodilin.repogrowth.collection.persistence.CollectionJobJdbcRepository;
import com.kholodilin.repogrowth.collection.persistence.CollectionRunJdbcRepository;
import com.kholodilin.repogrowth.common.config.CollectionProperties;
import com.kholodilin.repogrowth.common.logging.LogMdc;
import com.kholodilin.repogrowth.github.exception.GitHubException;
import com.kholodilin.repogrowth.repository.domain.GitHubOwner;
import com.kholodilin.repogrowth.repository.domain.Repository;
import com.kholodilin.repogrowth.repository.persistence.GitHubOwnerJdbcRepository;
import com.kholodilin.repogrowth.repository.persistence.RepositoryJdbcRepository;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.time.Duration;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class CollectionWorker {

    private final CollectionJobJdbcRepository jobRepository;
    private final CollectionRunJdbcRepository runRepository;
    private final RepositoryJdbcRepository repositoryJdbcRepository;
    private final GitHubOwnerJdbcRepository ownerJdbcRepository;
    private final CollectorRegistry collectorRegistry;
    private final RepositoryLock repositoryLock;
    private final RetryPolicy retryPolicy;
    private final CollectionProperties collectionProperties;
    private final TransactionTemplate transactionTemplate;

    public boolean poll(String workerId) {
        Optional<CollectionJob> claimed = transactionTemplate.execute(status ->
                jobRepository.claim(workerId, orDefault(collectionProperties.jobLease(), Duration.ofMinutes(5)))
        );
        if (claimed == null || claimed.isEmpty()) {
            return false;
        }
        process(claimed.get());
        return true;
    }

    private void process(CollectionJob job) {
        LogMdc.repositoryId(job.repositoryId());
        LogMdc.collectionRunId(job.collectionRunId());
        LogMdc.collectionJobId(job.id());
        Timer.Sample sample = Timer.start(Metrics.globalRegistry);
        try (Connection lockConnection = repositoryLock.openConnection()) {
            boolean locked = repositoryLock.tryLock(lockConnection, job.repositoryId());
            if (!locked) {
                CollectionJobStatus rollback = job.attempt() <= 1 ? CollectionJobStatus.READY : CollectionJobStatus.RETRY;
                jobRepository.releaseClaim(job.id(), rollback);
                log.info("Repository lock busy, job released jobType={}", job.jobType());
                return;
            }
            try {
                Repository repository = repositoryJdbcRepository.findById(job.repositoryId()).orElseThrow();
                GitHubOwner owner = ownerJdbcRepository.getById(repository.ownerId());
                log.info(
                        "Collection job started jobType={} repository={} attempt={}",
                        job.jobType(),
                        repository.fullName(),
                        job.attempt()
                );
                CollectionContext context = new CollectionContext(job, repository, owner.login());
                collectorRegistry.get(job.jobType()).collect(context);
                transactionTemplate.executeWithoutResult(status -> {
                    jobRepository.markSuccess(job.id());
                    runRepository.refreshAggregates(job.collectionRunId());
                    if (job.jobType() == CollectionJobType.TRAFFIC) {
                        repositoryJdbcRepository.setTrafficPermissionMissing(job.repositoryId(), false);
                    }
                });
                log.info(
                        "Collection job succeeded jobType={} repository={} attempt={}",
                        job.jobType(),
                        repository.fullName(),
                        job.attempt()
                );
            } finally {
                repositoryLock.unlock(lockConnection, job.repositoryId());
            }
        } catch (GitHubException ex) {
            handleFailure(job, ex.retryable(), ex.statusCode(), ex.errorCode().name(), ex.getMessage(), ex.rateLimitReset());
        } catch (Exception ex) {
            handleFailure(job, true, 0, "INTERNAL_ERROR", ex.getMessage(), null);
        } finally {
            sample.stop(Timer.builder("collection.duration").tag("jobType", job.jobType().name()).register(Metrics.globalRegistry));
            LogMdc.clearJob();
        }
    }

    private void handleFailure(
            CollectionJob job,
            boolean retryable,
            int statusCode,
            String errorCode,
            String message,
            java.time.Instant rateLimitReset
    ) {
        boolean willRetry = retryable && !retryPolicy.exhausted(job.attempt());
        if (willRetry) {
            log.warn(
                    "Collection job failed, will retry jobType={} errorCode={} attempt={} message={}",
                    job.jobType(),
                    errorCode,
                    job.attempt(),
                    message
            );
        } else {
            log.error(
                    "Collection job failed jobType={} errorCode={} attempt={} message={}",
                    job.jobType(),
                    errorCode,
                    job.attempt(),
                    message
            );
        }
        transactionTemplate.executeWithoutResult(status -> {
            if (job.jobType() == CollectionJobType.TRAFFIC
                    && statusCode == 403
                    && "GITHUB_API_ERROR".equals(errorCode)) {
                repositoryJdbcRepository.setTrafficPermissionMissing(job.repositoryId(), true);
            }
            if (willRetry) {
                jobRepository.markRetry(
                        job.id(),
                        retryPolicy.nextAttemptAt(job.attempt(), rateLimitReset),
                        errorCode,
                        message
                );
            } else {
                jobRepository.markFailed(job.id(), errorCode, message);
            }
            runRepository.refreshAggregates(job.collectionRunId());
        });
    }

    private Duration orDefault(Duration value, Duration fallback) {
        return value == null ? fallback : value;
    }
}
