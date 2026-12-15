package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.model.ExecutionSettings;
import com.kholodilin.collector.util.ConditionalGetPolicy;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT35-shaped — Conditional GET page keys isolate validators; 304 reuses only when body is cached.
 */
class ConditionalGetITTest {
  @Test
  void pageKeysIsolateSecondPageChangeFromFirst() {
    assertThat(ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 1))
        .isNotEqualTo(ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 2));
    ConditionalGetCache cache = new ConditionalGetCache();
    JsonMapper json = JsonMapper.builder().build();
    GitHubRequestLimiter limiter = Mockito.mock(GitHubRequestLimiter.class);
    var exchange =
        new GitHubResponseExchange(
            new ExecutionSettings(
                URI.create("https://api.github.com"),
                Duration.ofMinutes(1),
                Duration.ofMillis(250),
                Duration.ofSeconds(10),
                5,
                5,
                1024),
            json,
            new GitHubJsonProjector(json),
            limiter,
            Clock.systemUTC());
    ConditionalGetExchange conditional = new ConditionalGetExchange(cache, exchange);
    cache.put(
        ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 1),
        new ConditionalGetPolicy.Validators("\"p1\"", null),
        json.readTree("[{\"login\":\"a\"}]"));
    cache.put(
        ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 2),
        new ConditionalGetPolicy.Validators("\"p2\"", null),
        json.readTree("[{\"login\":\"b\"}]"));
    cache.invalidate(ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 2));
    assertThat(cache.find(ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 1))).isPresent();
    assertThat(cache.find(ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 2))).isEmpty();
    assertThat(
            conditional.validatorsFor(ConditionalGetPolicy.pageKey("/repos/o/r/contributors", 1)))
        .isPresent();
  }
}
