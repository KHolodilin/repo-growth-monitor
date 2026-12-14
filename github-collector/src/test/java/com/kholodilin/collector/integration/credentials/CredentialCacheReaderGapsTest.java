package com.kholodilin.collector.integration.credentials;

import static com.kholodilin.collector.contracts.CollectorProtocol.VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.benmanes.caffeine.cache.Ticker;
import com.kholodilin.collector.contracts.CollectorProtocol.AuthorizationScope;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.Parameters;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryTarget;
import com.kholodilin.collector.contracts.CollectorProtocol.TaskType;
import com.kholodilin.collector.model.BindingMissingException;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CredentialCacheReaderGapsTest {
  static final class Time extends Clock implements Ticker {
    Instant now = Instant.parse("2030-01-01T00:00:00Z");
    long nanos;

    void advance(Duration duration) {
      now = now.plus(duration);
      nanos += duration.toNanos();
    }

    public Instant instant() {
      return now;
    }

    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    public Clock withZone(ZoneId zone) {
      return this;
    }

    public long read() {
      return nanos;
    }
  }

  Time time;
  AtomicInteger version;
  ConcurrentHashMap<UUID, JobRequest> jobs;
  CredentialCacheStore store;
  CredentialCache cache;

  @BeforeEach
  void setUp() {
    time = new Time();
    version = new AtomicInteger(1);
    jobs = new ConcurrentHashMap<>();
    CredentialSettings settings =
        new CredentialSettings(
            Duration.ofHours(2),
            100,
            1,
            Duration.ofSeconds(5),
            Duration.ofSeconds(3),
            Duration.ofSeconds(10),
            List.of());
    store =
        new CredentialCacheStore(
            settings,
            time,
            CredentialCacheFactory.projects(settings, time, time),
            CredentialCacheFactory.secrets(settings, time, time));
    CredentialSecretFetcher fetcher = new CredentialSecretFetcher(store, this::resolve);
    cache = new CredentialCache(store, new CredentialCacheReader(store, fetcher));
  }

  @Test
  void missingSecretIsReloadedAndVersionChangeRetries() {
    JobRequest job = job("ctx");
    CredentialLease first = cache.get("rgm", job);
    store.secrets.invalidateAll();
    assertThat(cache.get("rgm", job).token()).isEqualTo(first.token());

    store.secrets.invalidateAll();
    version.set(2);
    assertThat(cache.get("rgm", job).credentialVersion()).isEqualTo("2");
  }

  @Test
  void expiredCachedSecretIsRejectedAndReloaded() {
    JobRequest job = job("ctx");
    cache.get("rgm", job);
    time.advance(Duration.ofHours(3));
    version.set(2);
    assertThat(cache.get("rgm", job).credentialVersion()).isEqualTo("2");
  }

  @Test
  void fetchFailureWhileReloadingMissingSecretFailsClosed() {
    JobRequest job = job("ctx");
    cache.get("rgm", job);
    store.secrets.invalidateAll();
    cache =
        new CredentialCache(
            store,
            new CredentialCacheReader(
                store,
                new CredentialSecretFetcher(
                    store,
                    (origin, request) -> {
                      throw new IllegalStateException("authority down");
                    })));
    assertThatThrownBy(() -> cache.get("rgm", job))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  @Test
  void unexpectedReaderFailureIsRethrown() {
    CredentialCacheReader reader = org.mockito.Mockito.mock(CredentialCacheReader.class);
    org.mockito.Mockito.when(
            reader.get(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()))
        .thenThrow(new IllegalStateException("boom"));
    CredentialCache failing = new CredentialCache(store, reader);
    assertThatThrownBy(() -> failing.get("rgm", job("ctx")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("boom");
  }

  @Test
  void contextRevocationQuarantinesWhenRejectBudgetIsExhausted() {
    JobRequest first = job("a");
    JobRequest second = job("b");
    cache.get("rgm", first);
    cache.invalidateContext("rgm", "a");
    cache.invalidateContext("rgm", "b");
    assertThatThrownBy(() -> cache.get("rgm", second))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  @Test
  void blankOriginAndExpiredDeadlineAreRejected() {
    JobRequest job = job("ctx");
    assertThatThrownBy(() -> cache.get(" ", job))
        .isInstanceOf(CredentialUnavailableException.class);
    assertThatThrownBy(() -> cache.get(null, job))
        .isInstanceOf(CredentialUnavailableException.class);
    JobRequest expired =
        new JobRequest(
            VERSION,
            job.requestId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            job.repository(),
            job.businessDate(),
            1,
            job.parameters(),
            job.destinationRef(),
            time.instant(),
            job.authorization());
    assertThatThrownBy(() -> cache.get("rgm", expired))
        .isInstanceOf(CredentialUnavailableException.class);
  }

  @Test
  void missingBindingIsRethrownOnFirstLoadAndOnSecretReload() {
    JobRequest job = job("ctx");
    cache =
        new CredentialCache(
            store,
            new CredentialCacheReader(
                store,
                new CredentialSecretFetcher(
                    store,
                    (origin, request) -> {
                      throw new BindingMissingException();
                    })));
    assertThatThrownBy(() -> cache.get("rgm", job)).isInstanceOf(BindingMissingException.class);

    JobRequest reload = job("reload");
    cache =
        new CredentialCache(
            store,
            new CredentialCacheReader(store, new CredentialSecretFetcher(store, this::resolve)));
    cache.get("rgm", reload);
    store.secrets.invalidateAll();
    cache =
        new CredentialCache(
            store,
            new CredentialCacheReader(
                store,
                new CredentialSecretFetcher(
                    store,
                    (origin, request) -> {
                      throw new BindingMissingException();
                    })));
    assertThatThrownBy(() -> cache.get("rgm", reload)).isInstanceOf(BindingMissingException.class);
  }

  private JobRequest job(String context) {
    JobRequest job =
        new JobRequest(
            VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            TaskType.STATS,
            new RepositoryTarget("202", "owner", "repo"),
            LocalDate.of(2030, 1, 1),
            1,
            Parameters.repository(),
            "rgm-results",
            time.instant().plus(Duration.ofHours(12)),
            new AuthorizationScope(context, "github-main"));
    jobs.put(job.jobId(), job);
    return job;
  }

  private CredentialLease resolve(String origin, CredentialRequest request) {
    JobRequest job = jobs.get(request.jobId());
    return new CredentialLease(
        VERSION,
        job.authorization().context(),
        job.authorization().credentialRef(),
        "" + version.get(),
        origin + "-secret-" + version.get(),
        null,
        time.instant().plus(Duration.ofHours(12)));
  }
}
