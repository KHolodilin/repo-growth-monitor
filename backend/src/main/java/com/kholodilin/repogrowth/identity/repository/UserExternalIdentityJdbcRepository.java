package com.kholodilin.repogrowth.identity.repository;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserExternalIdentityJdbcRepository {

  private final JdbcClient jdbc;

  public UserExternalIdentityJdbcRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<Long> findUserId(String provider, String subject) {
    return jdbc.sql(
            """
            SELECT user_id
            FROM user_external_identity
            WHERE provider = :provider AND subject = :subject
            """)
        .param("provider", provider)
        .param("subject", subject)
        .query(Long.class)
        .optional();
  }

  public Optional<Long> findUserIdByGitHubId(String provider, long githubId) {
    return jdbc.sql(
            """
            SELECT user_id
            FROM user_external_identity
            WHERE provider = :provider AND github_id = :githubId
            """)
        .param("provider", provider)
        .param("githubId", githubId)
        .query(Long.class)
        .optional();
  }

  public Optional<String> findGithubLoginByUserId(long userId) {
    return jdbc.sql(
            """
            SELECT github_login
            FROM user_external_identity
            WHERE user_id = :userId AND github_login IS NOT NULL
            ORDER BY updated_at DESC
            LIMIT 1
            """)
        .param("userId", userId)
        .query(String.class)
        .optional();
  }

  public void upsert(
      long userId, String provider, String subject, Long githubId, String githubLogin) {
    jdbc.sql(
            """
            INSERT INTO user_external_identity (
              user_id, provider, subject, github_id, github_login
            ) VALUES (
              :userId, :provider, :subject, :githubId, :githubLogin
            )
            ON CONFLICT (provider, subject) DO UPDATE SET
              user_id = EXCLUDED.user_id,
              github_id = EXCLUDED.github_id,
              github_login = EXCLUDED.github_login,
              updated_at = NOW()
            """)
        .param("userId", userId)
        .param("provider", provider)
        .param("subject", subject)
        .param("githubId", githubId)
        .param("githubLogin", githubLogin)
        .update();
  }
}
