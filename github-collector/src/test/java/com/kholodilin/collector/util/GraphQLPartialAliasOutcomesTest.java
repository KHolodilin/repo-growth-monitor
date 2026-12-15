package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** U22 / IT30 — GraphQL alias error classification for selective retry. */
class GraphQLPartialAliasOutcomesTest {

  @Test
  void permissionErrorsAreTerminal() {
    assertThat(GraphQLPartialAliasOutcomes.classifyAliasError("FORBIDDEN"))
        .isEqualTo(GraphQLPartialAliasOutcomes.Outcome.TERMINAL_ALIAS_FAILURE);
    assertThat(
            GraphQLPartialAliasOutcomes.classifyAliasError(
                "Resource not accessible by integration"))
        .isEqualTo(GraphQLPartialAliasOutcomes.Outcome.TERMINAL_ALIAS_FAILURE);
  }

  @Test
  void transientErrorsAreRetryable() {
    assertThat(GraphQLPartialAliasOutcomes.classifyAliasError("rate limit exceeded for alias"))
        .isEqualTo(GraphQLPartialAliasOutcomes.Outcome.RETRYABLE_ALIAS_FAILURE);
    assertThat(GraphQLPartialAliasOutcomes.classifyAliasError("timeout while resolving field"))
        .isEqualTo(GraphQLPartialAliasOutcomes.Outcome.RETRYABLE_ALIAS_FAILURE);
  }

  @Test
  void splitsRetryAndTerminalAliases() {
    Map<String, String> errors =
        Map.of(
            "denied", "FORBIDDEN",
            "slow", "rate limit exceeded",
            "gone", "Could not resolve to a Repository");
    assertThat(GraphQLPartialAliasOutcomes.aliasesToRetry(errors)).containsExactly("slow");
    assertThat(GraphQLPartialAliasOutcomes.terminalAliases(errors))
        .containsExactlyInAnyOrder("denied", "gone");
  }
}