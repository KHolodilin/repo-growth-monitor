package com.kholodilin.repogrowth.credentials.util;

import com.kholodilin.repogrowth.common.repository.SqlTime;
import java.time.Instant;
import java.util.UUID;

/** Shared JDBC argument packing for owner/user GitHub access-check inserts. */
public final class GitHubAccessCheckSql {

  private GitHubAccessCheckSql() {}

  public static Object[] insertArgs(
      UUID id,
      long scopeId,
      String credentialRef,
      long credentialVersion,
      String state,
      String resultCode,
      String summary,
      UUID collectionTaskId,
      Instant checkedAt,
      Instant createdAt,
      Instant updatedAt) {
    return new Object[] {
      id,
      scopeId,
      credentialRef,
      credentialVersion,
      state,
      resultCode,
      summary,
      collectionTaskId,
      SqlTime.ts(checkedAt),
      SqlTime.ts(createdAt),
      SqlTime.ts(updatedAt)
    };
  }
}
