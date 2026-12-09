package com.kholodilin.demoseed.model;

import lombok.Builder;

/** Catalog row counts after demo fixtures load. */
@Builder
public record SeedCounts(long owners, long repositories, long mockLogins) {

  @Override
  public String toString() {
    return "owners=" + owners + " repos=" + repositories + " mock_logins=" + mockLogins;
  }
}
