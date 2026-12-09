package com.kholodilin.demoseed.model;

/** Catalog row counts after demo fixtures load. */
public record SeedCounts(long owners, long repositories, long mockLogins) {

  @Override
  public String toString() {
    return "owners=" + owners + " repos=" + repositories + " mock_logins=" + mockLogins;
  }
}
