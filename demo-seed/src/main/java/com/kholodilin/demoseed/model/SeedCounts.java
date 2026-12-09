package com.kholodilin.demoseed.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/** Seeded row counts ({@code github_owner}, {@code repository}, {@code demo_mock_login}). */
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
