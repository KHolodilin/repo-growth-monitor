package com.kholodilin.collector.model.github;

/** Decoded README observation. */
public record ReadmeObservation(boolean present, String name, String sha, String text) {
  public static ReadmeObservation absent() {
    return new ReadmeObservation(false, null, null, null);
  }

  public static ReadmeObservation of(String name, String sha, String text) {
    return new ReadmeObservation(true, name, sha, text == null ? "" : text);
  }
}
