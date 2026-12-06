package com.kholodilin.repogrowth.events.service;

import com.kholodilin.repogrowth.events.model.ExternalActor;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import java.util.ArrayList;
import java.util.List;

/** Shared helpers for growth-event detectors. */
final class GrowthEventDetectionSupport {

  private GrowthEventDetectionSupport() {}

  static boolean hasExternalContributor(GitHubActivitySnapshot current, String ownerLogin) {
    return current.contributorsOrEmpty().stream()
        .anyMatch(contributor ->
            ExternalActor.isExternal(contributor.login(), contributor.type(), ownerLogin));
  }

  static List<Integer> newlyCrossed(
      List<Integer> already, int previous, int current, List<Integer> thresholds) {
    List<Integer> result = new ArrayList<>();
    for (int threshold : thresholds) {
      if (already.contains(threshold)) {
        continue;
      }
      if (previous < threshold && current >= threshold) {
        result.add(threshold);
      }
    }
    return result;
  }
}
