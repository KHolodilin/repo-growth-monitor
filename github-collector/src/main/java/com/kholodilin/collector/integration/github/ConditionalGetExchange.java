package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.ConditionalGetMustRefetchException;
import com.kholodilin.collector.util.ConditionalGetPolicy;
import com.kholodilin.collector.util.ConditionalGetPolicy.Outcome;
import com.kholodilin.collector.util.ConditionalGetPolicy.Validators;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import tools.jackson.databind.JsonNode;

/**
 * Applies Conditional GET validators and 304 reuse against {@link ConditionalGetCache} (TZ §7.4 /
 * U27 / IT35).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class ConditionalGetExchange {
  private final ConditionalGetCache cache;
  private final GitHubResponseExchange exchange;

  public Optional<Validators> validatorsFor(String pageKey) {
    return cache.find(pageKey).map(ConditionalGetCache.Entry::validators);
  }

  public JsonNode read(
      String pageKey,
      ConvertibleClientHttpResponse response,
      String observationKey,
      boolean optional)
      throws IOException {
    Objects.requireNonNull(pageKey, "pageKey");
    int status = response.getStatusCode().value();
    Optional<ConditionalGetCache.Entry> cached = cache.find(pageKey);
    Validators responseValidators =
        new Validators(
            response.getHeaders().getFirst(HttpHeaders.ETAG),
            response.getHeaders().getFirst(HttpHeaders.LAST_MODIFIED));
    if (status == 304) {
      Outcome outcome =
          ConditionalGetPolicy.onResponse(
              304, cached.map(c -> c.body() != null).orElse(false), responseValidators);
      exchange.observeOnly(status, response.getHeaders());
      if (outcome == Outcome.REUSE_CACHED_BODY) {
        return cached.orElseThrow().body();
      }
      cache.invalidate(pageKey);
      throw new ConditionalGetMustRefetchException(pageKey);
    }
    JsonNode body = exchange.read(response, observationKey, optional);
    if (status >= 200
        && status < 300
        && ConditionalGetPolicy.onResponse(status, true, responseValidators)
            == Outcome.APPLY_NEW_BODY
        && !responseValidators.isEmpty()) {
      cache.put(pageKey, responseValidators, body);
    }
    return body;
  }

  public JsonNode fetchWithOptionalRefetch(
      String pageKey,
      Function<Optional<Validators>, JsonNode> first,
      Function<Optional<Validators>, JsonNode> refetch) {
    try {
      return first.apply(validatorsFor(pageKey));
    } catch (ConditionalGetMustRefetchException ignored) {
      return refetch.apply(Optional.empty());
    }
  }
}
