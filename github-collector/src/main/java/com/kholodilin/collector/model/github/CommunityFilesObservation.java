package com.kholodilin.collector.model.github;

/** Community-profile file presence (no raw GitHub community JSON). */
public record CommunityFilesObservation(
    boolean present,
    boolean hasReadme,
    boolean hasLicense,
    boolean hasCodeOfConduct,
    boolean hasContributing,
    boolean hasIssueTemplate,
    boolean hasPullRequestTemplate) {
  public static CommunityFilesObservation absent() {
    return new CommunityFilesObservation(false, false, false, false, false, false, false);
  }
}
