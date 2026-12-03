package com.kholodilin.repogrowth.identity.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OwnerAdminJdbcRepository {

  public record OwnerAdminRow(
      long ownerId, long githubId, String login, String ownerType, boolean canManageGitHubAccess) {}

  private final JdbcClient jdbc;

  public OwnerAdminJdbcRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public boolean isAdmin(long userId, long ownerId) {
    return jdbc.sql(
            "SELECT 1 FROM owner_admin WHERE user_id = :userId AND owner_id = :ownerId LIMIT 1")
        .param("userId", userId)
        .param("ownerId", ownerId)
        .query(Integer.class)
        .optional()
        .isPresent();
  }

  public void grant(long userId, long ownerId) {
    jdbc.sql(
            """
            INSERT INTO owner_admin (user_id, owner_id)
            VALUES (:userId, :ownerId)
            ON CONFLICT (user_id, owner_id) DO NOTHING
            """)
        .param("userId", userId)
        .param("ownerId", ownerId)
        .update();
  }

  public boolean revoke(long userId, long ownerId) {
    return jdbc.sql("DELETE FROM owner_admin WHERE user_id = :userId AND owner_id = :ownerId")
            .param("userId", userId)
            .param("ownerId", ownerId)
            .update()
        > 0;
  }

  public List<OwnerAdminRow> listForUser(long userId) {
    return jdbc.sql(
            """
            SELECT o.id AS owner_id, o.github_id, o.login, o.owner_type
            FROM owner_admin a
            JOIN github_owner o ON o.id = a.owner_id
            WHERE a.user_id = :userId
            ORDER BY lower(o.login)
            """)
        .param("userId", userId)
        .query(
            (rs, rowNum) ->
                new OwnerAdminRow(
                    rs.getLong("owner_id"),
                    rs.getLong("github_id"),
                    rs.getString("login"),
                    rs.getString("owner_type"),
                    true))
        .list();
  }

  public Optional<Long> findOwnerIdByLogin(String login) {
    if (login == null || login.isBlank()) {
      return Optional.empty();
    }
    return jdbc.sql("SELECT id FROM github_owner WHERE lower(login) = lower(:login)")
        .param("login", login.trim())
        .query(Long.class)
        .optional();
  }

  public Optional<OwnerAdminRow> findOwnerByLogin(String login) {
    if (login == null || login.isBlank()) {
      return Optional.empty();
    }
    return jdbc.sql(
            """
            SELECT o.id AS owner_id, o.github_id, o.login, o.owner_type
            FROM github_owner o
            WHERE lower(o.login) = lower(:login)
            """)
        .param("login", login.trim())
        .query(
            (rs, rowNum) ->
                new OwnerAdminRow(
                    rs.getLong("owner_id"),
                    rs.getLong("github_id"),
                    rs.getString("login"),
                    rs.getString("owner_type"),
                    false))
        .optional();
  }
}
