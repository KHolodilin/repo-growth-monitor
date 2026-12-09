package com.kholodilin.demoseed.repository;

import org.springframework.jdbc.core.namedparam.SqlParameterSource;

/** Transaction-scoped demo-seed operations; hides {@link java.sql.Connection} from callers. */
public interface DemoSeedTx {

  void executeScript(String fileName) throws Exception;

  void insertConfig(SqlParameterSource params);
}
