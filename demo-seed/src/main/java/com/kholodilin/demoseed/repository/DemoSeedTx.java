package com.kholodilin.demoseed.repository;

import java.time.LocalDate;

/**
 * Transaction-scoped demo-seed operations. Callers use this API; JDBC connection stays in the
 * repository implementation ({@link DemoSeedConnectionTx}).
 */
public interface DemoSeedTx {

  void executeBootstrapScript(String fileName) throws Exception;

  void executeFixtureScript(String fileName) throws Exception;

  void insertConfig(
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate);
}
