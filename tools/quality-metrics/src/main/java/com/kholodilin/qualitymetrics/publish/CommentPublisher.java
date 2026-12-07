package com.kholodilin.qualitymetrics.publish;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure update-in-place logic for the PR quality comment. Marker: {@code <!--
 * rgm-quality-report:v1 -->}. Does not talk to GitHub itself — callers supply existing comments
 * and apply the decision via API.
 */
public final class CommentPublisher {
  public static final String MARKER = "<!-- rgm-quality-report:v1 -->";
  public static final String BOT_LOGIN_SUFFIX = "[bot]";

  public record ExistingComment(long id, String userLogin, String body) {}

  public record PublishDecision(
      boolean skip,
      String skipReason,
      Long updateCommentId,
      String body,
      boolean createNew) {}

  public record Freshness(
      String expectedHeadSha,
      String actualHeadSha,
      String expectedBaseSha,
      String actualBaseSha,
      long currentRunId,
      int currentAttempt,
      Long artifactRunId,
      Integer artifactAttempt) {}

  public PublishDecision decide(
      boolean prOpen,
      Freshness freshness,
      List<ExistingComment> existing,
      String markdownBody,
      String expectedAuthorLogin) {
    Objects.requireNonNull(freshness);
    Objects.requireNonNull(existing);
    Objects.requireNonNull(markdownBody);
    if (!prOpen) {
      return skip("PR is not open");
    }
    if (!Objects.equals(freshness.expectedHeadSha(), freshness.actualHeadSha())) {
      return skip(
          "stale head SHA: expected "
              + freshness.expectedHeadSha()
              + " actual "
              + freshness.actualHeadSha());
    }
    if (!Objects.equals(freshness.expectedBaseSha(), freshness.actualBaseSha())) {
      return skip(
          "base SHA mismatch: expected "
              + freshness.expectedBaseSha()
              + " actual "
              + freshness.actualBaseSha());
    }
    if (freshness.artifactRunId() != null
        && freshness.artifactRunId() != freshness.currentRunId()) {
      return skip(
          "artifact runId "
              + freshness.artifactRunId()
              + " does not match current run "
              + freshness.currentRunId());
    }
    if (freshness.artifactAttempt() != null
        && freshness.artifactAttempt() != freshness.currentAttempt()) {
      // Older attempt of the same run must not overwrite a newer attempt.
      if (freshness.artifactAttempt() < freshness.currentAttempt()) {
        return skip(
            "stale run attempt "
                + freshness.artifactAttempt()
                + " < current "
                + freshness.currentAttempt());
      }
    }
    if (!markdownBody.contains(MARKER)) {
      return skip("markdown missing required marker");
    }
    String body = ensureMarker(markdownBody);
    List<ExistingComment> owned = new ArrayList<>();
    for (ExistingComment c : existing) {
      if (c.body() != null && c.body().contains(MARKER) && authorMatches(c.userLogin(), expectedAuthorLogin)) {
        owned.add(c);
      }
    }
    if (owned.isEmpty()) {
      return new PublishDecision(false, null, null, body, true);
    }
    // Update the oldest matching comment; extras are left for humans (no silent deletes).
    ExistingComment primary = owned.get(0);
    return new PublishDecision(false, null, primary.id(), body, false);
  }

  public static String ensureMarker(String markdownBody) {
    if (markdownBody.contains(MARKER)) {
      return markdownBody;
    }
    return MARKER + "\n" + markdownBody;
  }

  private static boolean authorMatches(String login, String expected) {
    if (expected == null || expected.isBlank()) {
      // Accept GitHub Actions bot when expected author is unspecified.
      return login != null
          && (login.equals("github-actions[bot]") || login.endsWith(BOT_LOGIN_SUFFIX));
    }
    return expected.equals(login);
  }

  private static PublishDecision skip(String reason) {
    return new PublishDecision(true, reason, null, null, false);
  }
}
