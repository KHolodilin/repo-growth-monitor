package com.kholodilin.repogrowth.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.repogrowth.common.model.DemoUiIds;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import com.kholodilin.repogrowth.support.DemoSeedTestSupport;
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
      DemoSeedTestSupport.service(connection).load(DemoSeedSettings.ui(BASE_DATE));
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
    // Insert order: northstar → orbit → quasar → … (clean Docker volume ⇒ ids 1/2/3 for E2E).
    long northstarId =
        jdbc.sql("SELECT id FROM github_owner WHERE login = :login")
            .param("login", DemoUiIds.OWNER_LOGIN)
            .query(Long.class)
            .single();
    long orbitId =
        jdbc.sql("SELECT id FROM github_owner WHERE login = :login")
            .param("login", DemoUiIds.ORBIT_OWNER_LOGIN)
            .query(Long.class)
            .single();
    long quasarId =
        jdbc.sql("SELECT id FROM github_owner WHERE login = :login")
            .param("login", DemoUiIds.QUASAR_OWNER_LOGIN)
            .query(Long.class)
            .single();
    long minOwnerId = jdbc.sql("SELECT min(id) FROM github_owner").query(Long.class).single();
    assertThat(northstarId).isEqualTo(minOwnerId);
    assertThat(northstarId).isLessThan(orbitId);
    assertThat(orbitId).isLessThan(quasarId);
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

    // Referrers for northstar pulse-board on base date
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM traffic_referrer_snapshot t
                    JOIN repository r ON r.id = t.repository_id
                    WHERE r.github_id = 91001 AND t.snapshot_date = :d
                    """)
                .param("d", BASE_DATE)
                .query(Long.class)
                .single())
        .isEqualTo(5L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT views FROM traffic_referrer_snapshot t
                    JOIN repository r ON r.id = t.repository_id
                    WHERE r.github_id = 91001 AND t.snapshot_date = :d AND t.referrer = 'github.com'
                    """)
                .param("d", BASE_DATE)
                .query(Integer.class)
                .single())
        .isEqualTo(49); // demo_referrer_views(0, 29, 0) = 40 + 29/3

    // Service path for pulse-board
    assertThat(
            jdbc.sql(
                    """
                    SELECT path FROM traffic_path_snapshot t
                    JOIN repository r ON r.id = t.repository_id
                    WHERE r.github_id = 91001 AND t.snapshot_date = :d AND t.service_path = TRUE
                    """)
                .param("d", BASE_DATE)
                .query(String.class)
                .single())
        .isEqualTo("/northstar/pulse-board/graphs/traffic");

    // Contributor logins for northstar on base date
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository_daily_contributor_login l
                    JOIN repository r ON r.id = l.repository_id
                    WHERE r.github_id = 91001 AND l.stat_date = :d
                    """)
                .param("d", BASE_DATE)
                .query(Long.class)
                .single())
        .isEqualTo(1L + (91001L % 20)); // demo_contributor_count
    assertThat(
            jdbc.sql(
                    """
                    SELECT login FROM repository_daily_contributor_login l
                    JOIN repository r ON r.id = l.repository_id
                    WHERE r.github_id = 91001 AND l.stat_date = :d
                    ORDER BY login
                    LIMIT 1
                    """)
                .param("d", BASE_DATE)
                .query(String.class)
                .single())
        .isEqualTo("contrib-1");

    // Search / topic ranks on base date for pulse-board Primary query
    assertThat(
            jdbc.sql(
                    """
                    SELECT tracked_repository_position FROM search_run sr
                    JOIN search_query sq ON sq.id = sr.search_query_id
                    JOIN repository r ON r.id = sr.repository_id
                    WHERE r.github_id = 91001 AND sq.name = 'Primary' AND sr.business_date = :d
                    """)
                .param("d", BASE_DATE)
                .query(Integer.class)
                .single())
        .isEqualTo(35 - 29); // demo_rank(0, 29, 0) = LEAST(50, GREATEST(1, 35-29+0+0)) = 6
    assertThat(
            jdbc.sql(
                    """
                    SELECT tracked_repository_position FROM topic_run tr
                    JOIN topic_watch tw ON tw.id = tr.topic_watch_id
                    JOIN repository r ON r.id = tr.repository_id
                    WHERE r.github_id = 91001 AND tw.topic = 'observability' AND tw.language IS NULL
                      AND tr.business_date = :d
                    """)
                .param("d", BASE_DATE)
                .query(Integer.class)
                .single())
        .isEqualTo(6);

    // Growth event external_id
    assertThat(
            jdbc.sql(
                    """
                    SELECT external_id FROM growth_event e
                    JOIN repository r ON r.id = e.repository_id
                    WHERE r.github_id = 91001 AND e.type = 'README_SIGNIFICANTLY_CHANGED'
                    """)
                .query(String.class)
                .single())
        .isEqualTo("northstar:91001:readme");

    // Re-run is idempotent on stable keys
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(connection).load(DemoSeedSettings.ui(BASE_DATE));
    }
    assertThat(jdbc.sql("SELECT count(*) FROM repository").query(Long.class).single())
        .isEqualTo((long) DemoUiIds.UI_REPOSITORY_COUNT);
  }
}
