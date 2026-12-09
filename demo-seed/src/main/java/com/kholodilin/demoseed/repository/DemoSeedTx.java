package com.kholodilin.demoseed.repository;

import java.time.LocalDate;

/** Transaction-scoped demo-seed operations; hides {@link java.sql.Connection} from callers. */
public interface DemoSeedTx {

  void executeScript(String fileName) throws Exception;

  void insertConfig(
      String preset,
      long seed,
      Integer userCount,
      Integer ownerCount,
      Integer repositoryCount,
      int historyDays,
      LocalDate baseDate);
}
