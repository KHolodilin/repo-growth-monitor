package com.kholodilin.repogrowth.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.common.model.DemoUiIds;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import com.kholodilin.repogrowth.support.DemoSqlFixtureLoader;
import java.sql.Connection;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Locks the SQL {@code ui} preset to the historical Northstar formula contract (stable keys /
 * counts / sample metrics). Formerly compared live Java seed vs SQL; Java generator removed after
 * equivalence passed at tip {@code a5a42888}.
 */
class DemoSqlUiEquivalenceIT extends AbstractPostgresTest {

  static final LocalDate BASE_DATE = LocalDate.of(2026, 3, 9);

  @Autowired DataSource dataSource;
  @Autowired JdbcClient jdbc;

  @Test
  void sqlUiPresetMatchesHistoricalContract() throws Exception {
    wipeRepositoryData(jdbc);
    jdbc.sql("DELETE FROM demo_mock_login WHERE username LIKE 'gen-user-%'").update();
    try (Connection connection = dataSource.getConnection()) {
      DemoSqlFixtureLoader.load(connection, DemoSqlFixtureLoader.Params.ui(BASE_DATE));
    }

    assertThat(jdbc.sql("SELECT count(*) FROM github_owner").query(Long.class).single())
        .isEqualTo(34L);
    assertThat(jdbc.sql("SELECT count(*) FROM repository").query(Long.class).single())
        .isEqualTo((long) DemoUiIds.UI_REPOSITORY_COUNT);
    assertThat(
            jdbc.sql("SELECT login FROM github_owner WHERE github_id = :id")
                .param("id", DemoUiIds.OWNER_GITHUB_ID)
                .query(String.class)
                .single())
        .isEqualTo(DemoUiIds.OWNER_LOGIN);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository r
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login
                    """)
                .param("login", DemoUiIds.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L);

    // views = 40 + ordinal*19 + day*3 for pulse-board (ordinal 0) on base date (day 29)
    assertThat(
            jdbc.sql(
                    """
                    SELECT t.views FROM traffic_daily t
                    JOIN repository r ON r.id = t.repository_id
                    WHERE r.github_id = 91001 AND t.traffic_date = :d
                    """)
                .param("d", BASE_DATE)
                .query(Integer.class)
                .single())
        .isEqualTo(40 + 29 * 3);

    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM traffic_daily t
                    JOIN repository r ON r.id = t.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login
                    """)
                .param("login", DemoUiIds.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L * DemoUiIds.TRAFFIC_DAYS);

    assertThat(jdbc.sql("SELECT count(*) FROM demo_mock_login").query(Long.class).single())
        .isEqualTo(5L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT sync_on_boot FROM demo_mock_login WHERE username = 'newcomer'
                    """)
                .query(Boolean.class)
                .single())
        .isFalse();

    // Re-run is idempotent on stable keys
    try (Connection connection = dataSource.getConnection()) {
      DemoSqlFixtureLoader.load(connection, DemoSqlFixtureLoader.Params.ui(BASE_DATE));
    }
    assertThat(jdbc.sql("SELECT count(*) FROM repository").query(Long.class).single())
        .isEqualTo((long) DemoUiIds.UI_REPOSITORY_COUNT);
  }

  @Test
  void generatedPresetHonorsExplicitCountsAndSeed() throws Exception {
    wipeRepositoryData(jdbc);
    try (Connection connection = dataSource.getConnection()) {
      DemoSqlFixtureLoader.load(
          connection, DemoSqlFixtureLoader.Params.generated(7L, 8, 3, 10, 5, BASE_DATE));
    }
    assertThat(jdbc.sql("SELECT count(*) FROM github_owner").query(Long.class).single())
        .isEqualTo(3L);
    assertThat(jdbc.sql("SELECT count(*) FROM repository").query(Long.class).single())
        .isEqualTo(10L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM demo_mock_login WHERE username LIKE 'gen-user-%'
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(8L);

    // Same seed → same owner github ids
    var owners1 =
        jdbc.sql("SELECT github_id FROM github_owner ORDER BY github_id").query(Long.class).list();
    wipeRepositoryData(jdbc);
    try (Connection connection = dataSource.getConnection()) {
      DemoSqlFixtureLoader.load(
          connection, DemoSqlFixtureLoader.Params.generated(7L, 8, 3, 10, 5, BASE_DATE));
    }
    assertThat(
            jdbc.sql("SELECT github_id FROM github_owner ORDER BY github_id")
                .query(Long.class)
                .list())
        .isEqualTo(owners1);
  }
}
