package com.kholodilin.repogrowth.collection.repository;

/**
 * Request close state follows the latest task for each type/key. Superseded FAILED or CANCELLED
 * rows stay as history after Collect requeues work.
 */
final class CollectionRequestCloseSql {
  private CollectionRequestCloseSql() {}

  static final String IDLE_STATE =
      """
      CASE
        WHEN EXISTS (
          SELECT 1 FROM (
            SELECT DISTINCT ON (t.task_type, t.target_key) t.state
            FROM collection_task t
            WHERE t.request_id=r.id
            ORDER BY t.task_type, t.target_key, t.id DESC
          ) latest
          WHERE latest.state='FAILED'
        ) THEN 'FAILED'
        WHEN EXISTS (
          SELECT 1 FROM (
            SELECT DISTINCT ON (t.task_type, t.target_key) t.state
            FROM collection_task t
            WHERE t.request_id=r.id
            ORDER BY t.task_type, t.target_key, t.id DESC
          ) latest
          WHERE latest.state='CANCELLED'
        ) THEN 'CANCELLED'
        ELSE 'SUCCEEDED'
      END
      """;
}
