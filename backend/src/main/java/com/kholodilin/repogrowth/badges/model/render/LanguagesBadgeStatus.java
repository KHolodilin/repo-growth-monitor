package com.kholodilin.repogrowth.badges.model.render;

/** Data completeness shown on the Most used languages card. */
public enum LanguagesBadgeStatus {
  COMPLETE("Complete"),
  PARTIAL("Partial"),
  EMPTY("Empty"),
  COLLECTING("Collecting"),
  OUTDATED("Outdated");

  private final String label;

  LanguagesBadgeStatus(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }
}
