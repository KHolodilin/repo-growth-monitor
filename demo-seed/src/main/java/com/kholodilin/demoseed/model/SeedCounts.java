package com.kholodilin.demoseed.model;

import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.Accessors;

/** Catalog row counts after demo fixtures load. */
@Getter
@Accessors(fluent = true)
@Builder
@ToString(onlyExplicitlyIncluded = true)
@EqualsAndHashCode
public final class SeedCounts {

  private final long owners;
  private final long repositories;
  private final long mockLogins;

  public SeedCounts(long owners, long repositories, long mockLogins) {
    this.owners = owners;
    this.repositories = repositories;
    this.mockLogins = mockLogins;
  }

  @ToString.Include(name = "params", rank = 0)
  private String params() {
    return "owners=" + owners + " repos=" + repositories + " mock_logins=" + mockLogins;
  }
}
