package com.kholodilin.repogrowth.credentials.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.credentials.repository.UserGitHubAccessJdbcRepository.AccessCheckRow;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Postgres isolation: {@code findByIdForUser} must require matching {@code user_id}, not only the
 * check id.
 */
class UserGitHubAccessJdbcRepositoryIT extends AbstractPostgresTest {

  @Autowired UserGitHubAccessJdbcRepository checks;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void clean() {
    jdbc.update("DELETE FROM user_github_access_check");
  }

  @Test
  void findByIdForUserIsIsolatedToOwningUser() {
    UUID id = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    UUID taskId = UUID.fromString("11111111-2222-3333-4444-555555555555");
    Instant now = Instant.parse("2026-12-03T12:00:00Z");
    AccessCheckRow row =
        new AccessCheckRow(id, 42L, "user-42", 1L, "PENDING", null, null, taskId, now, now, now);
    checks.insert(row);

    assertThat(checks.findById(id)).contains(row);
    assertThat(checks.findByIdForUser(id, 42L)).contains(row);
    assertThat(checks.findByIdForUser(id, 99L)).isEmpty();
  }
}
