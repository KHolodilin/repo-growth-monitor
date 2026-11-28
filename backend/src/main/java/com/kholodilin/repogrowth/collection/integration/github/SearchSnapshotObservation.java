package com.kholodilin.repogrowth.collection.integration.github;

import java.util.List;

/**
 * Typed search/topic ranking payload from collector snapshot metadata. {@code allKnownPublic} is
 * true only when every item has an explicit {@code private:false} flag (missing/non-boolean/true
 * fails the public-only scope check).
 */
public record SearchSnapshotObservation(List<GitHubSearchItem> items, boolean allKnownPublic) {}
