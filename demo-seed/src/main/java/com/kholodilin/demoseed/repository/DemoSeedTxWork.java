package com.kholodilin.demoseed.repository;

/** Work executed inside a single JDBC transaction owned by {@link DemoSeedJdbcRepository}. */
@FunctionalInterface
public interface DemoSeedTxWork {

  void execute(DemoSeedTx tx) throws Exception;
}
