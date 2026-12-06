package com.kholodilin.collector.model.github;

/** Social preview / Open Graph observation. */
public record SocialPreview(
    boolean usable, Boolean usesCustomOpenGraphImage, String openGraphImageUrl) {
  public static SocialPreview unused() {
    return new SocialPreview(false, null, null);
  }
}
