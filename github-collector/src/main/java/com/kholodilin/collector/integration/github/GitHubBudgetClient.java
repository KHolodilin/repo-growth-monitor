package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.CredentialSettings;
import com.kholodilin.collector.model.CredentialUnavailableException;
import com.kholodilin.collector.util.HttpClients;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** HTTP client for RGM durable GitHub-budget acquire/report endpoints. */
@Slf4j
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubBudgetClient {
  private final CredentialSettings settings;
  private final RestClient client;

  @Autowired
  public GitHubBudgetClient(CredentialSettings settings) {
    this(
        settings,
        HttpClients.noRedirect(
            Objects.requireNonNull(settings, "settings").connectTimeout(),
            settings.readTimeout()));
  }

  GitHubBudgetClient(CredentialSettings settings, RestClient client) {
    this.settings = Objects.requireNonNull(settings, "settings");
    this.client = Objects.requireNonNull(client, "client");
  }

  public CredentialSettings.Origin authority(String origin) {
    return settings.origins().stream()
        .filter(o -> o.origin().equals(origin))
        .findFirst()
        .orElseThrow(CredentialUnavailableException::new);
  }

  public <T> T post(String origin, String action, Object body, Class<T> type) {
    CredentialSettings.Origin authority = authority(origin);
    try {
      return client
          .post()
          .uri(
              authority.endpoint().toString().replaceAll("/+$", "")
                  + "/internal/v1/github-budget/"
                  + action)
          .headers(h -> h.setBearerAuth(authority.serviceToken()))
          .contentType(MediaType.APPLICATION_JSON)
          .body(body)
          .exchange(
              (request, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                  throw new CredentialUnavailableException();
                }
                return type == Void.class ? null : response.bodyTo(type);
              });
    } catch (RuntimeException error) {
      log.warn("GitHub budget {} denied origin={} reason={}", action, origin, error.toString());
      throw new CredentialUnavailableException();
    }
  }

  public void report(String origin, UUID permitId, GitHubActivePermit permit) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("permitId", permitId);
    body.put("status", permit.status);
    body.put("remaining", permit.remaining);
    body.put("resetAt", permit.reset);
    body.put("retryAt", permit.retry);
    try {
      post(origin, "report", body, Void.class);
    } catch (RuntimeException unavailable) {
      // Durable permit expiry remains conservative; no fresh local budget is minted.
      log.warn(
          "GitHub budget report failed origin={} permitId={} status={}",
          origin,
          permitId,
          permit.status,
          unavailable);
    }
  }
}
