package com.kholodilin.demoseed.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/** Catalog row counts after demo fixtures load. */
@Data
@Accessors(fluent = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeedCounts {

  private long owners;
  private long repositories;
  private long mockLogins;
}
