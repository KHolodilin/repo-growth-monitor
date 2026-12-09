package com.kholodilin.repogrowth.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.demoseed.model.DemoSeedSettings;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import com.kholodilin.repogrowth.support.DemoSeedTestSupport;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Generated-mode parameter matrix: scale, uneven distribution, seed repeatability/variance, and
 * invalid-parameter rollback.
 */
class DemoSqlGeneratedModeIT extends AbstractPostgresTest {

  static final LocalDate BASE_DATE = LocalDate.of(2026, 3, 9);

  @Autowired DataSource dataSource;
  @Autowired JdbcClient jdbc;

  @Test
  void userCount100CreatesOrdinaryUsersPlusCanonicalAndSkipsNewcomerAppUser() throws Exception {
    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(
              connection, DemoSeedSettings.generated(11L, 100, 2, 4, 5, BASE_DATE))
          .run();
    }

    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM demo_mock_login WHERE username LIKE 'gen-user-%'
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(100L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM demo_mock_login
                    WHERE username IN ('admin','admin2','user','blocked','newcomer')
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(5L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT sync_on_boot FROM demo_mock_login WHERE username = 'newcomer'
                    """)
                .query(Boolean.class)
                .single())
        .isFalse();
    // Product account for newcomer is created only on first login / requireSynced — not by seed.
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM app_users
                    WHERE oidc_issuer = 'mock' AND oidc_sub = 'newcomer'
                    """)
                .query(Long.class)
                .single())
        .isZero();
  }

  @Test
  void unevenOwnerRepoSharesAreDeterministicAndSumToTotal() throws Exception {
    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(
              connection, DemoSeedSettings.generated(42L, 3, 4, 11, 5, BASE_DATE))
          .run();
    }

    assertThat(jdbc.sql("SELECT count(*) FROM github_owner").query(Long.class).single())
        .isEqualTo(4L);
    assertThat(jdbc.sql("SELECT count(*) FROM repository").query(Long.class).single())
        .isEqualTo(11L);

    List<String> shares = ownerShareSignatures();
    assertThat(shares).hasSize(4);
    long total =
        shares.stream().mapToLong(sig -> Long.parseLong(sig.substring(sig.indexOf(':') + 1))).sum();
    assertThat(total).isEqualTo(11L);
    assertThat(
            shares.stream()
                .map(sig -> Integer.parseInt(sig.substring(sig.indexOf(':') + 1)))
                .distinct())
        .as("expected uneven per-owner shares for seed=42, 4 owners, 11 repos")
        .hasSizeGreaterThan(1);

    // Exact per-owner shares must be stable for the same seed/params.
    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(
              connection, DemoSeedSettings.generated(42L, 3, 4, 11, 5, BASE_DATE))
          .run();
    }
    assertThat(ownerShareSignatures()).isEqualTo(shares);
  }

  @Test
  void sameSeedRepeatsOwnerAndRepoGithubIds() throws Exception {
    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    var params = DemoSeedSettings.generated(7L, 8, 3, 10, 5, BASE_DATE);
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(connection, params).run();
    }
    List<Long> owners1 =
        jdbc.sql("SELECT github_id FROM github_owner ORDER BY github_id").query(Long.class).list();
    List<Long> repos1 =
        jdbc.sql("SELECT github_id FROM repository ORDER BY github_id").query(Long.class).list();

    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(connection, params).run();
    }
    assertThat(
            jdbc.sql("SELECT github_id FROM github_owner ORDER BY github_id")
                .query(Long.class)
                .list())
        .isEqualTo(owners1);
    assertThat(
            jdbc.sql("SELECT github_id FROM repository ORDER BY github_id")
                .query(Long.class)
                .list())
        .isEqualTo(repos1);
  }

  @Test
  void differentSeedChangesDistribution() throws Exception {
    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(
              connection, DemoSeedSettings.generated(1L, null, 5, 17, 5, BASE_DATE))
          .run();
    }
    List<String> sharesSeed1 = ownerShareSignatures();

    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(
              connection, DemoSeedSettings.generated(999L, null, 5, 17, 5, BASE_DATE))
          .run();
    }
    List<String> sharesSeed999 = ownerShareSignatures();
    assertThat(sharesSeed999).isNotEqualTo(sharesSeed1);
  }

  @Test
  void omittedUserCountDefaultsToDeterministicRangeTwoToFive() throws Exception {
    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(
              connection, DemoSeedSettings.generated(3L, null, 2, 4, 5, BASE_DATE))
          .run();
    }
    long first =
        jdbc.sql(
                """
                SELECT count(*) FROM demo_mock_login WHERE username LIKE 'gen-user-%'
                """)
            .query(Long.class)
            .single();
    assertThat(first).isBetween(2L, 5L);

    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(
              connection, DemoSeedSettings.generated(3L, null, 2, 4, 5, BASE_DATE))
          .run();
    }
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM demo_mock_login WHERE username LIKE 'gen-user-%'
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(first);
  }

  @Test
  void invalidUiCountsFailWithoutPartialOwners() throws Exception {
    wipeRepositoryData(jdbc);
    clearGeneratedLogins();
    assertThat(jdbc.sql("SELECT count(*) FROM github_owner").query(Long.class).single()).isZero();

    try (Connection connection = dataSource.getConnection()) {
      assertThatThrownBy(() ->
              DemoSeedTestSupport.service(
                      connection, DemoSeedSettings.forLoad("ui", 1L, 5, null, null, 30, BASE_DATE))
                  .run())
          .isInstanceOf(SQLException.class)
          .hasMessageContaining("ui preset rejects");
    }

    assertThat(jdbc.sql("SELECT count(*) FROM github_owner").query(Long.class).single()).isZero();
    assertThat(jdbc.sql("SELECT count(*) FROM repository").query(Long.class).single()).isZero();
  }

  @Test
  void invalidGeneratedCountsFailWithoutPartialOwners() throws Exception {
    wipeRepositoryData(jdbc);
    clearGeneratedLogins();

    try (Connection connection = dataSource.getConnection()) {
      assertThatThrownBy(() ->
              DemoSeedTestSupport.service(
                      connection, DemoSeedSettings.generated(1L, 2, 0, 3, 5, BASE_DATE))
                  .run())
          .isInstanceOf(SQLException.class);
    }
    assertThat(jdbc.sql("SELECT count(*) FROM github_owner").query(Long.class).single()).isZero();

    try (Connection connection = dataSource.getConnection()) {
      assertThatThrownBy(() ->
              DemoSeedTestSupport.service(
                      connection, DemoSeedSettings.generated(1L, 2, 3, 0, 5, BASE_DATE))
                  .run())
          .isInstanceOf(SQLException.class);
    }
    assertThat(jdbc.sql("SELECT count(*) FROM github_owner").query(Long.class).single()).isZero();
  }

  private List<String> ownerShareSignatures() {
    return jdbc.sql(
            """
            SELECT o.login || ':' || count(r.id)
            FROM github_owner o
            JOIN repository r ON r.owner_id = o.id
            GROUP BY o.login
            ORDER BY o.login
            """)
        .query(String.class)
        .list();
  }

  private void clearGeneratedLogins() {
    jdbc.sql("DELETE FROM demo_mock_login WHERE username LIKE 'gen-user-%'").update();
  }
}
