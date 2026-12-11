package com.kholodilin.repogrowth.catalog.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Catalog-owned read of search_query counts for repository health. Reading a shared table does not
 * grant write rights; search remains the write owner.
 */
@RequiredArgsConstructor
@Repository
public class CatalogSearchQueryReadJdbcRepository {
  private final JdbcClient jdbc;

  public int countByRepository(long repositoryId) {
    return jdbc.sql("SELECT COUNT(*) FROM search_query WHERE repository_id = :repositoryId")
        .param("repositoryId", repositoryId)
        .query(Integer.class)
        .single();
  }
}
