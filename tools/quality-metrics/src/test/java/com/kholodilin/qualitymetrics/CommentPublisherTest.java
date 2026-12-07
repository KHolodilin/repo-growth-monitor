package com.kholodilin.qualitymetrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.qualitymetrics.publish.CommentPublisher;
import java.util.List;
import org.junit.jupiter.api.Test;

class CommentPublisherTest {
  private final CommentPublisher publisher = new CommentPublisher();

  @Test
  void createsThenUpdatesWithoutDuplicateMarkerLogic() {
    String body = CommentPublisher.MARKER + "\nhello";
    CommentPublisher.Freshness freshness =
        new CommentPublisher.Freshness("h1", "h1", "b1", "b1", 10, 1, 10L, 1);
    var create =
        publisher.decide(true, freshness, List.of(), body, "github-actions[bot]");
    assertThat(create.skip()).isFalse();
    assertThat(create.createNew()).isTrue();

    var update =
        publisher.decide(
            true,
            freshness,
            List.of(new CommentPublisher.ExistingComment(42, "github-actions[bot]", body)),
            body + "\nupdated",
            "github-actions[bot]");
    assertThat(update.createNew()).isFalse();
    assertThat(update.updateCommentId()).isEqualTo(42L);
  }

  @Test
  void rejectsStaleRunAttempt() {
    String body = CommentPublisher.MARKER + "\nhello";
    CommentPublisher.Freshness freshness =
        new CommentPublisher.Freshness("h1", "h1", "b1", "b1", 10, 2, 10L, 1);
    var decision = publisher.decide(true, freshness, List.of(), body, null);
    assertThat(decision.skip()).isTrue();
    assertThat(decision.skipReason()).contains("stale run attempt");
  }

  @Test
  void rejectsStaleHeadShaFromArtifactVersusLivePr() {
    String body = CommentPublisher.MARKER + "\nhello";
    // expected = live PR head; actual = artifact-recorded head
    CommentPublisher.Freshness freshness =
        new CommentPublisher.Freshness("live-head", "artifact-head", "b1", "b1", 10, 1, 10L, 1);
    var decision = publisher.decide(true, freshness, List.of(), body, "github-actions[bot]");
    assertThat(decision.skip()).isTrue();
    assertThat(decision.skipReason()).contains("stale head SHA");
  }
}
