package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.configuration.CollectorRestClientConfiguration;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.integration.credentials.CredentialedGitHubRequest;
import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubQuotaKey;
import com.kholodilin.collector.model.GitHubRequestFailureException;
import com.kholodilin.collector.model.GitHubSourceUnavailableException;
import com.kholodilin.collector.model.PublicAccessSettings;
import com.kholodilin.collector.util.AccessSourceGuard;
import com.kholodilin.collector.util.AccessSourcePolicy;
import com.kholodilin.collector.util.AccessSourcePolicy.Options;
import com.kholodilin.collector.util.AccessSourcePolicy.SourceKind;
import com.kholodilin.collector.util.AccessSourcePolicy.Visibility;
import com.kholodilin.collector.util.ConditionalGetPolicy;
import com.kholodilin.collector.util.ConditionalGetPolicy.Validators;
import com.kholodilin.collector.util.GitHubHttp;
import com.kholodilin.collector.util.QuotaIdentityPolicy;
import java.net.URI;
import java.time.Clock;
import java.util.Optional;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.*;

/**
 * GitHub HTTP observation fetch and response projection. Routes assigned-client, public-bot and
 * anonymous REST according to {@link AccessSourcePolicy} (TZ §5). No local storage.
 */
@Slf4j
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubSourceReader {
  private final ExecutionSettings properties;

  @Qualifier(CollectorRestClientConfiguration.GITHUB_API_REST_CLIENT)
  private final RestClient client;

  private final CredentialedGitHubRequest requests;
  private final ConditionalGetExchange conditional;
  private final GitHubRequestLimiter limiter;
  private final GitHubPermitAcquirer acquirer;
  private final Clock clock;

  public JsonNode fetch(
      String trustedOrigin,
      JobRequest job,
      String key,
      String method,
      String path,
      String body,
      boolean optional) {
    if (!job.deadlineAt().isAfter(clock.instant())) {
      throw new GitHubSourceUnavailableException();
    }
    PublicAccessSettings publicAccess = properties.publicAccess();
    Visibility visibility = visibilityOf(job);
    Options options =
        new Options(
            publicAccess.enabled(),
            publicAccess.botConfigured(),
            publicAccess.anonymousConfigured());
    SourceKind chosen = AccessSourcePolicy.select(job.type(), visibility, options);
    // GraphQL forbids anonymous — upgrade to bot when configured, else assigned client.
    if ("/graphql".equals(path) && chosen == SourceKind.ANONYMOUS_REST) {
      chosen = publicAccess.botConfigured() ? SourceKind.PUBLIC_BOT : SourceKind.ASSIGNED_CLIENT;
    }
    AccessSourceGuard.assertAllowed(job, visibility, chosen, publicAccess.enabled());
    String resource = resourceFor(path);
    String pageKey =
        ConditionalGetPolicy.pageKey(scopePrefix(trustedOrigin, job, chosen) + path, null);
    boolean conditionalGet = "GET".equalsIgnoreCase(method) && body == null;
    return switch (chosen) {
      case ASSIGNED_CLIENT ->
          assignedFetch(
              trustedOrigin,
              job,
              key,
              method,
              path,
              body,
              optional,
              resource,
              pageKey,
              conditionalGet);
      case PUBLIC_BOT ->
          publicBotFetch(
              trustedOrigin,
              job,
              key,
              method,
              path,
              body,
              optional,
              resource,
              pageKey,
              conditionalGet);
      case ANONYMOUS_REST ->
          anonymousFetch(
              trustedOrigin,
              job,
              key,
              method,
              path,
              body,
              optional,
              resource,
              pageKey,
              conditionalGet);
    };
  }

  private JsonNode assignedFetch(
      String origin,
      JobRequest job,
      String key,
      String method,
      String path,
      String body,
      boolean optional,
      String resource,
      String pageKey,
      boolean conditionalGet) {
    return limiter.withRequest(
        origin,
        job,
        resource,
        () ->
            eachPhysicalGet(
                conditionalGet,
                pageKey,
                validators ->
                    requests.execute(
                        origin,
                        job,
                        token ->
                            exchangeOnce(
                                token, method, path, body, key, optional, pageKey, validators))));
  }

  private JsonNode publicBotFetch(
      String origin,
      JobRequest job,
      String key,
      String method,
      String path,
      String body,
      boolean optional,
      String resource,
      String pageKey,
      boolean conditionalGet) {
    PublicAccessSettings publicAccess = properties.publicAccess();
    if (!publicAccess.botConfigured()) {
      throw new GitHubSourceUnavailableException();
    }
    String identity = publicAccess.requireBotQuotaIdentity();
    String token = publicAccess.requireBotToken();
    GitHubQuotaKey quota =
        new GitHubQuotaKey(origin, GitHubPermitAcquirer.PUBLIC_BOT_REF, identity);
    return limiter.withRequest(
        origin,
        job,
        resource,
        () ->
            eachPhysicalGet(
                conditionalGet,
                pageKey,
                validators -> {
                  try (CredentialedGitHubRequest.Permit _ =
                      activatePublic(origin, job, resource, quota, identity)) {
                    return exchangeOnce(
                        token, method, path, body, key, optional, pageKey, validators);
                  }
                }));
  }

  private JsonNode anonymousFetch(
      String origin,
      JobRequest job,
      String key,
      String method,
      String path,
      String body,
      boolean optional,
      String resource,
      String pageKey,
      boolean conditionalGet) {
    PublicAccessSettings publicAccess = properties.publicAccess();
    if (!publicAccess.anonymousConfigured()) {
      throw new GitHubSourceUnavailableException();
    }
    String identity = QuotaIdentityPolicy.forAnonymousEgress(publicAccess.anonymousEgressGroup());
    GitHubQuotaKey quota = new GitHubQuotaKey(origin, GitHubPermitAcquirer.ANONYMOUS_REF, identity);
    return limiter.withRequest(
        origin,
        job,
        resource,
        () ->
            eachPhysicalGet(
                conditionalGet,
                pageKey,
                validators -> {
                  try (CredentialedGitHubRequest.Permit _ =
                      activatePublic(origin, job, resource, quota, identity)) {
                    // IT25 — anonymous REST must not send Authorization.
                    return exchangeOnce(
                        null, method, path, body, key, optional, pageKey, validators);
                  }
                }));
  }

  private CredentialedGitHubRequest.Permit activatePublic(
      String origin, JobRequest job, String resource, GitHubQuotaKey key, String quotaIdentity) {
    GitHubPermitAcquirer.Acquired acquired =
        acquirer.acquirePublic(origin, job, resource, key, quotaIdentity);
    // Mirror GitHubRequestLimiter.activate without nested acquire: beginSend then wrap.
    return limiter.activatePublicPermit(acquired);
  }

  /**
   * Each GitHub GET takes its own permit. A 304 without a cached body must not reuse the first
   * permit for the follow-up GET, so a ban installed between the two calls can stop the second.
   */
  private JsonNode eachPhysicalGet(
      boolean conditionalGet, String pageKey, Function<Optional<Validators>, JsonNode> once) {
    try {
      if (!conditionalGet) {
        return once.apply(Optional.empty());
      }
      return conditional.fetchWithOptionalRefetch(pageKey, once, once);
    } catch (GitHubRequestFailureException failure) {
      // Public bot and anonymous REST do not pass through CredentialedGitHubRequest.execute.
      // Map them the same way so a 429 with Retry-After is a WAIT, not a technical retry.
      throw failure.toSemantic();
    }
  }

  private JsonNode exchangeOnce(
      String token,
      String method,
      String path,
      String body,
      String key,
      boolean optional,
      String pageKey,
      Optional<Validators> validators) {
    var request =
        client
            .method(HttpMethod.valueOf(method))
            .uri(URI.create(properties.apiBaseUrl().toString().replaceAll("/+$", "") + path))
            .headers(h -> {
              if (token != null && !token.isBlank()) {
                h.setBearerAuth(token);
              }
              h.set(HttpHeaders.ACCEPT, GitHubHttp.ACCEPT_JSON);
              h.set(GitHubHttp.API_VERSION_HEADER, GitHubHttp.API_VERSION);
              validators.ifPresent(v -> {
                if (v.etag() != null) {
                  h.set(HttpHeaders.IF_NONE_MATCH, v.etag());
                }
                if (v.lastModified() != null) {
                  h.set(HttpHeaders.IF_MODIFIED_SINCE, v.lastModified());
                }
              });
            })
            .contentType(MediaType.APPLICATION_JSON);
    if (body != null) {
      request.body(body);
    }
    return request.exchange((sent, response) -> conditional.read(pageKey, response, key, optional));
  }

  /**
   * Confirmed public scope when Collect parameters mark publicOnly (search/topics/public repos).
   */
  static Visibility visibilityOf(JobRequest job) {
    if (job.parameters() != null && job.parameters().publicOnly()) {
      return Visibility.PUBLIC;
    }
    return Visibility.UNKNOWN;
  }

  private static String scopePrefix(String origin, JobRequest job, SourceKind source) {
    String context =
        job.authorization() == null ? "legacy" : String.valueOf(job.authorization().context());
    String credential =
        switch (source) {
          case PUBLIC_BOT -> GitHubPermitAcquirer.PUBLIC_BOT_REF;
          case ANONYMOUS_REST -> GitHubPermitAcquirer.ANONYMOUS_REF;
          case ASSIGNED_CLIENT ->
              job.authorization() == null
                  ? "legacy"
                  : String.valueOf(job.authorization().credentialRef());
        };
    String target = job.repository() == null ? "none" : String.valueOf(job.repository().githubId());
    String generation =
        job.authorization() == null || job.authorization().context() == null
            ? "0"
            : Integer.toHexString(job.authorization().context().hashCode());
    return origin
        + "|"
        + context
        + "|"
        + credential
        + "|src:"
        + source.name()
        + "|vg:"
        + generation
        + "|t:"
        + target
        + "|";
  }

  private static String resourceFor(String path) {
    if (path.startsWith("/search/")) {
      return "search";
    }
    if (path.equals("/graphql")) {
      return "graphql";
    }
    return "core";
  }
}
