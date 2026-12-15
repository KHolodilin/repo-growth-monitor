package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * IT31-shaped: GraphQL target lists split at max target boundaries; oversize batches are rejected
 * at query build time instead of silently truncating.
 */
class GraphQLBatchSplitLimitsITTest {

  @Test
  void targetSplitStaysBoundedAtMaxTargets() {
    int max = GraphQLRepositoryBatchQuery.DEFAULT_MAX_TARGETS;
    List<Target> twelve = new ArrayList<>();
    for (int i = 0; i < 12; i++) {
      twelve.add(new Target("r" + i, "o", "repo" + i));
    }
    List<List<Target>> chunks = new ArrayList<>();
    for (int i = 0; i < twelve.size(); i += max) {
      chunks.add(twelve.subList(i, Math.min(i + max, twelve.size())));
    }
    assertThat(chunks).hasSize(2);
    assertThat(chunks.get(0)).hasSize(10);
    GraphQLRepositoryBatchQuery.document(chunks.get(0));
    GraphQLRepositoryBatchQuery.document(chunks.get(1));
    assertThatThrownBy(() -> GraphQLRepositoryBatchQuery.document(twelve))
        .isInstanceOf(IllegalArgumentException.class);
    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    journal.record(java.time.Instant.EPOCH, "node", "graphql", "/graphql", null, 1, 200);
    journal.record(java.time.Instant.EPOCH, "node", "graphql", "/graphql", null, 1, 200);
    assertThat(journal.countResource("graphql")).isEqualTo(2);
  }
}
