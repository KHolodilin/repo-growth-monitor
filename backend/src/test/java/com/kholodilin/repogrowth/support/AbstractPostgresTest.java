package com.kholodilin.repogrowth.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Import(DemoMockLoginBootstrap.class)
public abstract class AbstractPostgresTest {

  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:18.6")
          .withDatabaseName("repogrowth")
          .withUsername("postgres")
          .withPassword("postgres")
          // Many SpringBootTest property sets each open a Hikari pool against one shared container.
          .withCommand("postgres", "-c", "max_connections=300");

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    // Keep CURRENT_DATE aligned with the app Clock (UTC), not the host JVM zone.
    registry.add("spring.datasource.hikari.connection-init-sql", () -> "SET TIME ZONE 'UTC'");
    registry.add("spring.datasource.hikari.maximum-pool-size", () -> "3");
    registry.add("spring.datasource.hikari.minimum-idle", () -> "0");
    registry.add("collection.planner.from", () -> "00:00");
    registry.add("collection.planner.to", () -> "23:59");
    registry.add("collection.workers", () -> "0");
    registry.add("search.workers", () -> "0");
    registry.add("app.timezone", () -> "UTC");
    registry.add("spring.task.scheduling.enabled", () -> "false");
    registry.add("auth.provider", () -> "mock");
    registry.add("auth.production", () -> "false");
    registry.add("management.server.port", () -> "-1");
  }

  protected void wipeRepositoryData(JdbcClient jdbcClient) {
    jdbcClient.sql("DELETE FROM badge_daily_stat").update();
    jdbcClient.sql("DELETE FROM badge_kit_block").update();
    jdbcClient.sql("DELETE FROM badge").update();
    jdbcClient.sql("DELETE FROM badge_kit").update();
    jdbcClient.sql("DELETE FROM repository_path_alias").update();
    jdbcClient.sql("DELETE FROM github_owner_alias").update();
    jdbcClient.sql("DELETE FROM competitor_profile").update();
    jdbcClient.sql("DELETE FROM topic_result").update();
    jdbcClient.sql("DELETE FROM topic_run").update();
    jdbcClient.sql("DELETE FROM topic_watch").update();
    jdbcClient.sql("DELETE FROM search_result").update();
    jdbcClient.sql("DELETE FROM search_run").update();
    jdbcClient.sql("DELETE FROM search_query").update();
    jdbcClient.sql("DELETE FROM growth_event").update();
    jdbcClient.sql("DELETE FROM growth_event_setting").update();
    jdbcClient.sql("DELETE FROM growth_event_state").update();
    jdbcClient.sql("DELETE FROM collection_job").update();
    jdbcClient.sql("DELETE FROM collection_run").update();
    jdbcClient.sql("DELETE FROM planner_snapshot_slot").update();
    jdbcClient.sql("DELETE FROM traffic_path_snapshot").update();
    jdbcClient.sql("DELETE FROM traffic_referrer_snapshot").update();
    jdbcClient.sql("DELETE FROM traffic_daily").update();
    jdbcClient.sql("DELETE FROM repository_daily_contributor_login").update();
    jdbcClient.sql("DELETE FROM repository_daily_stats").update();
    jdbcClient.sql("DELETE FROM repository_health").update();
    jdbcClient.sql("DELETE FROM repository_topics").update();
    jdbcClient.sql("DELETE FROM owner_github_access_check").update();
    jdbcClient.sql("DELETE FROM owner_admin").update();
    jdbcClient.sql("DELETE FROM repository").update();
    jdbcClient.sql("DELETE FROM github_owner").update();
  }
}
