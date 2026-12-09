package com.kholodilin.repogrowth.identity.service;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Resolves the single GitHub owner login this install's admin manages. Mock stacks set {@code
 * rgm.mock.admin-owner}; otherwise the most-tracked owner among tracked repositories is used.
 */
@RequiredArgsConstructor
@Service
public class AdminOwnerService {

  private final JdbcClient jdbc;

  @Value("${rgm.mock.admin-owner:}")
  private final String mockAdminOwner;

  private String normalizedMockAdminOwner() {
    return mockAdminOwner == null ? "" : mockAdminOwner.trim();
  }

  public Optional<String> ownerLogin() {
    if (!normalizedMockAdminOwner().isEmpty()) {
      return Optional.of(normalizedMockAdminOwner());
    }
    List<String> logins =
        jdbc.sql(
                """
                SELECT o.login
                FROM github_owner o
                JOIN repository r ON r.owner_id = o.id
                WHERE r.tracking_enabled
                GROUP BY o.login
                ORDER BY count(*) DESC, lower(o.login)
                """)
            .query(String.class)
            .list();
    if (logins.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(logins.getFirst());
  }

  public String adminRepositoriesPath() {
    return ownerLogin()
        .map(login -> "/admin/owners/" + login + "/repositories")
        .orElse("/admin/repositories");
  }
}
