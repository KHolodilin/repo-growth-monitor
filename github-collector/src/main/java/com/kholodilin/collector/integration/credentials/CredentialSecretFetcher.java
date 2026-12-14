package com.kholodilin.collector.integration.credentials;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialLease;
import com.kholodilin.collector.contracts.CollectorProtocol.CredentialRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.model.BindingMissingException;
import com.kholodilin.collector.model.CredentialMapping;
import com.kholodilin.collector.model.CredentialProjectKey;
import com.kholodilin.collector.model.CredentialSecret;
import com.kholodilin.collector.model.CredentialSecretKey;
import com.kholodilin.collector.model.CredentialUnavailableException;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Resolves and caches a credential secret for one project mapping. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "collector.credentials.enabled", havingValue = "true")
public final class CredentialSecretFetcher {
  private final CredentialCacheStore store;
  private final CredentialResolver resolver;

  public CredentialMapping load(CredentialProjectKey project, JobRequest job) {
    try {
      CredentialSecret secret = fetch(project, job);
      CredentialSecretKey key = key(project.origin(), secret.lease());
      store.secrets.put(key, secret);
      return new CredentialMapping(key, secret.until());
    } catch (BindingMissingException missing) {
      throw missing;
    } catch (RuntimeException error) {
      log.warn(
          "Credential secret load failed; backing off origin={} githubId={} reason={}",
          project.origin(),
          project.githubId(),
          error.toString());
      return new CredentialMapping(
          null, store.clock.instant().plus(store.settings.failureBackoff()));
    }
  }

  public CredentialSecret fetch(CredentialProjectKey project, JobRequest job) {
    try {
      store.requireAllowed(project);
      CredentialLease lease = resolve(project, job);
      requireMatching(project, lease);
      Instant until = window(lease, job.deadlineAt());
      if (!until.isAfter(store.clock.instant())) {
        throw new CredentialUnavailableException();
      }
      store.requireAllowed(project);
      return new CredentialSecret(lease, until);
    } catch (BindingMissingException missing) {
      log.warn(
          "Credential secret fetch denied origin={} githubId={} reason=binding number is missing",
          project.origin(),
          project.githubId());
      throw missing;
    } catch (RuntimeException error) {
      log.warn(
          "Credential secret fetch denied origin={} githubId={} reason={}",
          project.origin(),
          project.githubId(),
          error.toString());
      throw new CredentialUnavailableException();
    }
  }

  private CredentialLease resolve(CredentialProjectKey project, JobRequest job) {
    return resolver.resolve(
        project.origin(),
        new CredentialRequest(CollectorProtocol.VERSION, job.jobId(), job.attemptId()));
  }

  private void requireMatching(CredentialProjectKey project, CredentialLease lease) {
    if (!project.context().equals(lease.authorizationContext())
        || !project.ref().equals(lease.credentialRef())
        || store.rejected.contains(key(project.origin(), lease))) {
      throw new CredentialUnavailableException();
    }
  }

  private Instant window(CredentialLease lease, Instant deadline) {
    Instant until = store.clock.instant().plus(store.settings.ttl());
    if (until.isAfter(lease.cacheValidUntil())) {
      until = lease.cacheValidUntil();
    }
    if (lease.expiresAt() != null && until.isAfter(lease.expiresAt())) {
      until = lease.expiresAt();
    }
    if (until.isAfter(deadline)) {
      until = deadline;
    }
    return until;
  }

  public static CredentialSecretKey key(String origin, CredentialLease lease) {
    return new CredentialSecretKey(
        origin, lease.authorizationContext(), lease.credentialRef(), lease.credentialVersion());
  }
}
