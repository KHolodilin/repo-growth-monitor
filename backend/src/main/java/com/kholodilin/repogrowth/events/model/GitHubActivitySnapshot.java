package com.kholodilin.repogrowth.events.model;

import java.time.Instant;
import java.util.List;

public record GitHubActivitySnapshot(
    ActivityRepository repository,
    String readmeText,
    String readmeSha,
    Instant readmeCommittedAt,
    List<ActivityIssue> issues,
    List<ActivityPull> pulls,
    List<ActivityRelease> releases,
    List<ActivityContributor> contributors,
    /** Null when this collection could not read the social preview. */
    Boolean customSocialPreview,
    String socialPreviewUrl) {
  public List<ActivityIssue> issuesOrEmpty() {
    return issues == null ? List.of() : issues;
  }

  public List<ActivityPull> pullsOrEmpty() {
    return pulls == null ? List.of() : pulls;
  }

  public List<ActivityRelease> releasesOrEmpty() {
    return releases == null ? List.of() : releases;
  }

  public List<ActivityContributor> contributorsOrEmpty() {
    return contributors == null ? List.of() : contributors;
  }
}
