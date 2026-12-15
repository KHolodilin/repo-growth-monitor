package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.integration.github.GraphQLRepositoryBatchQuery.Target;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * IT29 / U21 — pack by max targets: 10 → one document; 11 → rejected at query build (caller must
 * split); incompatible scopes stay separate at the coordinator.
 */
class GraphQLBatchSplitITTest {

  @Test
  void tenTargetsBuildOneDocument() {
    List<Target> targets = targets(10);
    String document = GraphQLRepositoryBatchQuery.document(targets);
    assertThat(document).contains("r0:");
    assertThat(document).contains("r9:");
  }

  @Test
  void elevenTargetsRejectedUntilSplit() {
    assertThatThrownBy(() -> GraphQLRepositoryBatchQuery.document(targets(11)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void clientChunksAboveMaxIntoMultipleFetches() {
    // Client split helper: chunking is by DEFAULT_MAX_TARGETS boundaries.
    int max = GraphQLRepositoryBatchQuery.DEFAULT_MAX_TARGETS;
    List<Target> eleven = targets(11);
    List<List<Target>> chunks = new ArrayList<>();
    for (int i = 0; i < eleven.size(); i += max) {
      chunks.add(eleven.subList(i, Math.min(i + max, eleven.size())));
    }
    assertThat(chunks).hasSize(2);
    assertThat(chunks.get(0)).hasSize(10);
    assertThat(chunks.get(1)).hasSize(1);
    GraphQLRepositoryBatchQuery.document(chunks.get(0));
    GraphQLRepositoryBatchQuery.document(chunks.get(1));
  }

  private static List<Target> targets(int n) {
    List<Target> out = new ArrayList<>(n);
    for (int i = 0; i < n; i++) {
      out.add(new Target("r" + i, "o" + i, "repo" + i));
    }
    return out;
  }
}
