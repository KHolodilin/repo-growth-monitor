package com.kholodilin.repogrowth.collection.integration.github;

/** Typed social-preview fields extracted from GitHub snapshot metadata JSON. */
public record SocialPreviewObservation(
    Boolean usesCustomOpenGraphImage, String openGraphImageUrl) {}
