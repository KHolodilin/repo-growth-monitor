package com.kholodilin.repogrowth.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(properties = "rgm.mock.seed-northstar=true")
class NorthstarMockSeedIT extends AbstractPostgresTest {

  @Autowired NorthstarMockSeed seed;
  @Autowired JdbcClient jdbc;

  @Test
  void seedsNorthstarOwnerReposAndThirtyDaysOfMetrics() {
    assertThat(
            jdbc.sql("SELECT login FROM github_owner WHERE github_id = :id")
                .param("id", NorthstarMockSeed.OWNER_GITHUB_ID)
                .query(String.class)
                .single())
        .isEqualTo(NorthstarMockSeed.OWNER_LOGIN);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository r
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L); // includes two 100-char Top5 seed repos
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM traffic_daily t
                    JOIN repository r ON r.id = t.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L * NorthstarMockSeed.TRAFFIC_DAYS);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository_daily_stats s
                    JOIN repository r ON r.id = s.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L * NorthstarMockSeed.TRAFFIC_DAYS);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository r
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login AND r.public_dashboard_enabled
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(11L); // trust-vault remains private
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM traffic_referrer_snapshot s
                    JOIN repository r ON r.id = s.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L * NorthstarMockSeed.TRAFFIC_DAYS * 5L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM traffic_path_snapshot s
                    JOIN repository r ON r.id = s.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login AND s.service_path = FALSE
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L * NorthstarMockSeed.TRAFFIC_DAYS * 3L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM search_query q
                    JOIN repository r ON r.id = q.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login AND r.public_search_enabled
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(11L * 2L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM topic_watch w
                    JOIN repository r ON r.id = w.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login AND w.language IS NOT NULL AND w.enabled
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L * 3L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM growth_event e
                    JOIN repository r ON r.id = e.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login AND e.category = 'PROMOTION'
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isGreaterThanOrEqualTo(20L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM github_owner
                    WHERE github_id >= :base AND github_id < :end
                    """)
                .param("base", NorthstarMockSeed.DIRECTORY_OWNER_GITHUB_ID_BASE)
                .param(
                    "end",
                    NorthstarMockSeed.DIRECTORY_OWNER_GITHUB_ID_BASE
                        + NorthstarMockSeed.DIRECTORY_OWNER_COUNT)
                .query(Long.class)
                .single())
        .isEqualTo((long) NorthstarMockSeed.DIRECTORY_OWNER_COUNT);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository r
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.github_id >= :base AND o.github_id < :end
                      AND r.public_dashboard_enabled AND r.visibility = 'PUBLIC'
                    """)
                .param("base", NorthstarMockSeed.DIRECTORY_OWNER_GITHUB_ID_BASE)
                .param(
                    "end",
                    NorthstarMockSeed.DIRECTORY_OWNER_GITHUB_ID_BASE
                        + NorthstarMockSeed.DIRECTORY_OWNER_COUNT)
                .query(Long.class)
                .single())
        .isEqualTo(45L); // 15 owners × 2 repos + 15 owners × 1 repo
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM traffic_daily t
                    JOIN repository r ON r.id = t.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login LIKE 'atlas-%'
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(45L * NorthstarMockSeed.TRAFFIC_DAYS);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM traffic_referrer_snapshot s
                    JOIN repository r ON r.id = s.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = 'atlas-01'
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(2L * NorthstarMockSeed.TRAFFIC_DAYS * 5L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM search_query q
                    JOIN repository r ON r.id = q.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = 'atlas-02' AND r.public_search_enabled
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(2L); // one repo × two queries
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM topic_watch w
                    JOIN repository r ON r.id = w.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = 'atlas-03' AND w.language IS NOT NULL AND w.enabled
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(2L * 3L); // two repos × three topics (language-scoped)
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM growth_event e
                    JOIN repository r ON r.id = e.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = 'atlas-01'
                    """)
                .query(Long.class)
                .single())
        .isGreaterThanOrEqualTo(14L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository_daily_stats s
                    JOIN repository r ON r.id = s.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = 'atlas-01' AND s.contributor_logins_collected
                    """)
                .query(Long.class)
                .single())
        .isEqualTo(2L * NorthstarMockSeed.TRAFFIC_DAYS);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository_daily_contributor_login c
                    JOIN repository r ON r.id = c.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = 'atlas-01' AND c.stat_date = CURRENT_DATE
                    """)
                .query(Long.class)
                .single())
        .isBetween(2L, 40L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository_daily_stats s
                    JOIN repository r ON r.id = s.repository_id
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = 'atlas-02' AND s.contributor_logins_collected
                    """)
                .query(Long.class)
                .single())
        .isZero();

    // Simulate a sibling IT that left orbit/beacon under a non-canonical github_id.
    long orbitOwnerId =
        jdbc.sql("SELECT id FROM github_owner WHERE github_id = :id")
            .param("id", NorthstarMockSeed.ORBIT_OWNER_GITHUB_ID)
            .query(Long.class)
            .single();
    jdbc.sql(
            """
            UPDATE repository SET github_id = :wrongId
            WHERE owner_id = :ownerId AND lower(name) = 'beacon'
            """)
        .param("wrongId", 91_051L)
        .param("ownerId", orbitOwnerId)
        .update();

    // Second pass exercises idempotent update paths, including owner+name adoption.
    seed.run(new DefaultApplicationArguments());
    assertThat(
            jdbc.sql(
                    """
                    SELECT github_id FROM repository
                    WHERE owner_id = :ownerId AND lower(name) = 'beacon'
                    """)
                .param("ownerId", orbitOwnerId)
                .query(Long.class)
                .single())
        .isEqualTo(NorthstarMockSeed.ORBIT_REPO_GITHUB_ID_BASE);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM repository r
                    JOIN github_owner o ON o.id = r.owner_id
                    WHERE o.login = :login
                    """)
                .param("login", NorthstarMockSeed.OWNER_LOGIN)
                .query(Long.class)
                .single())
        .isEqualTo(12L);
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM github_owner
                    WHERE github_id >= :base AND github_id < :end
                    """)
                .param("base", NorthstarMockSeed.DIRECTORY_OWNER_GITHUB_ID_BASE)
                .param(
                    "end",
                    NorthstarMockSeed.DIRECTORY_OWNER_GITHUB_ID_BASE
                        + NorthstarMockSeed.DIRECTORY_OWNER_COUNT)
                .query(Long.class)
                .single())
        .isEqualTo((long) NorthstarMockSeed.DIRECTORY_OWNER_COUNT);
  }
}
