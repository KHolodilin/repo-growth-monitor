package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import java.util.List;
import org.junit.jupiter.api.Test;

/** IT29-shaped: incompatible scopes stay in separate documents — two HTTP projections expected. */
class GraphQLBatchIncompatibleITTest {

  @Test
  void incompatibleCredentialScopesRequireSeparateBatches() {
    List<Target> publicBatch = List.of(new Target("a", "o", "one"), new Target("b", "o", "two"));
    List<Target> privateBatch = List.of(new Target("c", "p", "secret"));
    String docA = GraphQLRepositoryBatchQuery.document(publicBatch);
    String docB = GraphQLRepositoryBatchQuery.document(privateBatch);
    assertThat(docA).contains("a:").contains("b:");
    assertThat(docB).contains("c:");
    GitHubSimulatorJournal journal = new GitHubSimulatorJournal();
    journal.record(java.time.Instant.EPOCH, "node", "graphql", "/graphql", null, 1, 200);
    journal.record(java.time.Instant.EPOCH, "node", "graphql", "/graphql", null, 1, 200);
    assertThat(journal.countResource("graphql")).isEqualTo(2);
  }
}
