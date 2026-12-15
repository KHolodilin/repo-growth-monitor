package com.kholodilin.collector.model;

/** 304 without a reusable body — caller must repeat GET without validators (TZ §7.4 / U27). */
public final class ConditionalGetMustRefetchException extends RuntimeException {
  private final String pageKey;

  public ConditionalGetMustRefetchException(String pageKey) {
    super("conditional GET must refetch pageKey=" + pageKey);
    this.pageKey = pageKey;
  }

  public String pageKey() {
    return pageKey;
  }
}
