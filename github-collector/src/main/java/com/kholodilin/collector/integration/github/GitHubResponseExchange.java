package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.model.GitHubRequestFailureException;
import com.kholodilin.collector.util.GitHubHttp;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Decodes one GitHub HTTP response into projected observation JSON. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class GitHubResponseExchange {
  private final ExecutionSettings properties;
  private final JsonMapper json;
  private final GitHubJsonProjector projector;
  private final GitHubRequestLimiter limiter;
  private final Clock clock;

  public JsonNode read(ConvertibleClientHttpResponse response, String key, boolean optional)
      throws IOException {
    int status = response.getStatusCode().value();
    observeOnly(
        optional && status == HttpStatus.NOT_FOUND.value() ? HttpStatus.OK.value() : status,
        response.getHeaders());
    if (optional && status == HttpStatus.NOT_FOUND.value()) {
      return json.readTree("null");
    }
    if (!response.getStatusCode().is2xxSuccessful()) {
      return failureOrOptionalNull(response, status, optional);
    }
    return successBody(response, key);
  }

  /** Records rate-limit headers without consuming the body (used for Conditional GET 304). */
  public void observeOnly(int status, HttpHeaders headers) {
    limiter.observe(status, headers);
  }

  private JsonNode failureOrOptionalNull(
      ConvertibleClientHttpResponse response, int status, boolean optional) throws IOException {
    Instant retry = retryAt(response.getHeaders());
    if (status == HttpStatus.FORBIDDEN.value()) {
      String message =
          new String(response.getBody().readNBytes(4096), StandardCharsets.UTF_8)
              .toLowerCase(Locale.ROOT);
      if (retry == null && message.contains("rate limit")) {
        retry = clock.instant().plusSeconds(60);
      }
    }
    if (optional && status == HttpStatus.FORBIDDEN.value() && retry == null) {
      return json.readTree("null");
    }
    throw new GitHubRequestFailureException(status, retry);
  }

  private JsonNode successBody(ConvertibleClientHttpResponse response, String key)
      throws IOException {
    byte[] bytes = response.getBody().readNBytes(properties.maximumPayloadBytes() * 4 + 1);
    if (bytes.length > properties.maximumPayloadBytes() * 4) {
      throw new GitHubRequestFailureException(HttpStatus.CONTENT_TOO_LARGE.value());
    }
    JsonNode parsed = bytes.length == 0 ? json.readTree("null") : json.readTree(bytes);
    if ("repository-metrics-batch".equals(key)) {
      limiter.noteCost(graphqlCost(parsed));
    }
    if (key.equals("contributor-count")) {
      return contributorCount(parsed, response.getHeaders().getFirst(HttpHeaders.LINK));
    }
    return projector.project(key, parsed);
  }

  private JsonNode contributorCount(JsonNode parsed, String link) {
    long total = parsed.size();
    if (link != null) {
      for (String segment : link.split(",")) {
        if (segment.contains("rel=\"last\"")) {
          var matcher = Pattern.compile("[?&]page=([0-9]+)").matcher(segment);
          if (matcher.find()) {
            total = Long.parseLong(matcher.group(1));
          }
        }
      }
    }
    var count = json.createObjectNode();
    count.put("total", total);
    return count;
  }

  private static Long graphqlCost(JsonNode parsed) {
    if (parsed == null || !parsed.isObject()) {
      return null;
    }
    Long fromExtensions = nestedCost(parsed.get("extensions"), "cost", "actualQueryCost");
    if (fromExtensions != null) {
      return fromExtensions;
    }
    return nestedCost(parsed.get("data"), "rateLimit", "cost");
  }

  private static Long nestedCost(JsonNode parent, String objectName, String field) {
    if (parent == null || !parent.isObject()) {
      return null;
    }
    JsonNode child = parent.get(objectName);
    if (child == null || !child.isObject() || !child.hasNonNull(field)) {
      return null;
    }
    return nonnegative(child.get(field));
  }

  private static Long nonnegative(JsonNode node) {
    if (node == null || !node.isNumber()) {
      return null;
    }
    long value = node.asLong();
    return value < 0 ? null : value;
  }

  private Instant retryAt(HttpHeaders headers) {
    try {
      String after = headers.getFirst(HttpHeaders.RETRY_AFTER);
      if (after != null) {
        return clock.instant().plusSeconds(Long.parseLong(after));
      }
    } catch (RuntimeException ignored) {
      // Fall through to rate-limit reset headers.
    }
    try {
      String remaining = headers.getFirst(GitHubHttp.RATE_LIMIT_REMAINING);
      String reset = headers.getFirst(GitHubHttp.RATE_LIMIT_RESET);
      if ("0".equals(remaining) && reset != null) {
        return Instant.ofEpochSecond(Long.parseLong(reset));
      }
    } catch (RuntimeException ignored) {
      // No retry hint available.
    }
    return null;
  }
}
