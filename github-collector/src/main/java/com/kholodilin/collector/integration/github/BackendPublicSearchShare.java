package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.configuration.CollectorRestClientConfiguration;
import com.kholodilin.collector.integration.github.PublicPageTransport.PublicPageClaim;
import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.github.SearchObservation;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Claims a public page from the backend so only one collector process performs the GitHub HTTP. A
 * page that is not entirely public is not stored.
 */
@Slf4j
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class BackendPublicSearchShare implements PublicSearchShare {
  private static final int MAX_POLLS = 250;
  private static final long POLL_MILLIS = 200;

  private final PublicPageTransport transport;
  private final JsonMapper json;
  private final int maxPolls;

  @Autowired
  public BackendPublicSearchShare(
      CredentialSettings settings,
      @Qualifier(CollectorRestClientConfiguration.CREDENTIAL_REST_CLIENT) RestClient client,
      JsonMapper json) {
    this(new HttpPublicPageTransport(settings, client), json);
  }

  BackendPublicSearchShare(PublicPageTransport transport, JsonMapper json) {
    this(transport, json, MAX_POLLS);
  }

  BackendPublicSearchShare(PublicPageTransport transport, JsonMapper json, int maxPolls) {
    this.transport = transport;
    this.json = json;
    this.maxPolls = maxPolls < 1 ? 1 : maxPolls;
  }

  @Override
  public SearchObservation load(
      String origin, String observationKey, Supplier<SearchObservation> fetch) {
    for (int attempt = 0; attempt < maxPolls; attempt++) {
      PublicPageClaim claim = claimOrNull(origin, observationKey);
      if (claim == null) {
        return fetch.get();
      }
      if ("ready".equals(claim.status())) {
        SearchObservation ready = readReady(observationKey, claim);
        return ready != null ? ready : fetch.get();
      }
      if ("fetch".equals(claim.status())) {
        return publish(origin, observationKey, fetch);
      }
      if (!pause(claim.retryAt())) {
        return fetch.get();
      }
    }
    return fetch.get();
  }

  private PublicPageClaim claimOrNull(String origin, String observationKey) {
    try {
      return transport.claim(origin, observationKey);
    } catch (RuntimeException error) {
      log.warn("Public page claim unavailable key={} reason={}", observationKey, error.toString());
      return null;
    }
  }

  private SearchObservation readReady(String observationKey, PublicPageClaim claim) {
    if (claim.page() == null || claim.page().isBlank()) {
      return null;
    }
    try {
      return json.readValue(claim.page(), SearchObservation.class);
    } catch (RuntimeException error) {
      log.warn("Public page unreadable key={} reason={}", observationKey, error.toString());
      return null;
    }
  }

  private SearchObservation publish(
      String origin, String observationKey, Supplier<SearchObservation> fetch) {
    SearchObservation page;
    try {
      page = fetch.get();
    } catch (RuntimeException error) {
      releaseQuietly(origin, observationKey);
      throw error;
    }
    if (page.allPublic()) {
      storeQuietly(origin, observationKey, page);
    } else {
      releaseQuietly(origin, observationKey);
    }
    return page;
  }

  private void storeQuietly(String origin, String observationKey, SearchObservation page) {
    try {
      transport.complete(origin, observationKey, json.writeValueAsString(page));
    } catch (RuntimeException error) {
      log.warn("Public page publish failed key={} reason={}", observationKey, error.toString());
    }
  }

  private void releaseQuietly(String origin, String observationKey) {
    try {
      transport.release(origin, observationKey);
    } catch (RuntimeException error) {
      log.warn("Public page release failed key={} reason={}", observationKey, error.toString());
    }
  }

  /** Short poll so a waiter observes the stored page without sleeping out the whole claim lease. */
  private static boolean pause(Instant until) {
    long millis = POLL_MILLIS;
    if (until != null) {
      long remaining = Duration.between(Instant.now(), until).toMillis();
      if (remaining < millis) {
        millis = Math.max(remaining + 25, 25);
      }
    }
    try {
      Thread.sleep(millis);
      return true;
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
