package com.kholodilin.collector.integration.github;

import com.kholodilin.collector.util.ConditionalGetPolicy.Validators;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Process-local ETag / Last-Modified store for Conditional GET (TZ §7.4 / U27). Keys must include
 * access scope so private observations never leak across clients.
 */
@Component
@ConditionalOnProperty(
    name = {
      "collector.execution.enabled",
      "collector.runtime.enabled",
      "collector.credentials.enabled"
    },
    havingValue = "true")
public final class ConditionalGetCache {
  public record Entry(Validators validators, JsonNode body) {
    public Entry {
      Objects.requireNonNull(validators, "validators");
      Objects.requireNonNull(body, "body");
    }
  }

  private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

  public Optional<Entry> find(String pageKey) {
    Objects.requireNonNull(pageKey, "pageKey");
    return Optional.ofNullable(entries.get(pageKey));
  }

  public void put(String pageKey, Validators validators, JsonNode body) {
    Objects.requireNonNull(pageKey, "pageKey");
    if (validators == null || validators.isEmpty()) {
      entries.remove(pageKey);
      return;
    }
    entries.put(pageKey, new Entry(validators, body));
  }

  public void invalidate(String pageKey) {
    Objects.requireNonNull(pageKey, "pageKey");
    entries.remove(pageKey);
  }

  public void clear() {
    entries.clear();
  }
}
