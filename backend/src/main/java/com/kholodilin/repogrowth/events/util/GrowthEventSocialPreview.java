package com.kholodilin.repogrowth.events.util;

import com.kholodilin.repogrowth.events.model.CandidateEvent;
import com.kholodilin.repogrowth.events.model.GitHubActivitySnapshot;
import com.kholodilin.repogrowth.events.model.GrowthEventCatalog;
import com.kholodilin.repogrowth.events.model.GrowthEventState;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Social-preview discoverability detections. */
public final class GrowthEventSocialPreview {

  private GrowthEventSocialPreview() {}

  public static List<CandidateEvent> detect(
      GrowthEventState previous,
      GitHubActivitySnapshot current,
      Instant collectedAt,
      String repositoryUrl) {
    Boolean previousCustom = previous.customSocialPreview();
    Boolean currentCustom = current.customSocialPreview();
    if (previousCustom == null || currentCustom == null) {
      return List.of();
    }
    String previousUrl = normalize(previous.socialPreviewUrl());
    String currentUrl =
        Boolean.TRUE.equals(currentCustom) ? normalize(current.socialPreviewUrl()) : null;
    String title = titleFor(previousCustom, currentCustom, previousUrl, currentUrl);
    if (title == null) {
      return List.of();
    }
    String externalId =
        "social-preview:"
            + previousCustom
            + ":"
            + Objects.requireNonNullElse(previousUrl, "")
            + ">"
            + currentCustom
            + ":"
            + Objects.requireNonNullElse(currentUrl, "");
    return List.of(
        new CandidateEvent(
            collectedAt,
            GrowthEventCatalog.CATEGORY_DISCOVERABILITY,
            GrowthEventCatalog.SOCIAL_PREVIEW_CHANGED,
            title,
            currentUrl,
            repositoryUrl,
            GrowthEventCatalog.SOURCE_GITHUB,
            externalId));
  }

  private static String titleFor(
      boolean previousCustom, boolean currentCustom, String previousUrl, String currentUrl) {
    if (!previousCustom && currentCustom) {
      return "Social preview set";
    }
    if (previousCustom && currentCustom && !Objects.equals(previousUrl, currentUrl)) {
      return "Social preview changed";
    }
    if (previousCustom && !currentCustom) {
      return "Social preview removed";
    }
    return null;
  }

  private static String normalize(String value) {
    return value == null ? "" : value.trim();
  }
}
