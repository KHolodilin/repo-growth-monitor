package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.JobRequest;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.collector.contracts.CollectorProtocol.LanguageBytesObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.Metric;
import com.kholodilin.collector.contracts.CollectorProtocol.OwnerObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.RepositoryObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.ResultDelivery;
import com.kholodilin.collector.contracts.CollectorProtocol.Snapshot;
import com.kholodilin.collector.contracts.CollectorProtocol.SourceObservation;
import com.kholodilin.collector.contracts.CollectorProtocol.TrafficDay;
import com.kholodilin.repogrowth.RepoGrowthMonitorApplication;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import liquibase.Contexts;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * IT40: upgrade a pre-optimization database, finish the old assignment on the new node, roll the
 * optimization back, and restart. Rights, history, the shared budget and the ban survive.
 */
class SchemaUpgradeIT {

  private static final String BEFORE = "db/changelog/it40-before-036.yaml";
  private static final String OPTIMIZATION = "db/changelog/036-budget-begin-send.yaml";

  @Test
  void it40UpgradeRollbackAndRestartKeepRightsHistoryBudgetAndBans() throws Exception {
    PostgreSQLContainer postgres =
        new PostgreSQLContainer("postgres:18.6")
            .withDatabaseName("repogrowth")
            .withUsername("postgres")
            .withPassword("postgres");
    postgres.start();
    try {
      migrate(postgres, BEFORE);
      Seed seed = seedPreMigration(postgres);
      migrate(postgres, OPTIMIZATION);
      assertDurable(postgres, seed, true);

      try (ConfigurableApplicationContext ctx = start(postgres)) {
        finishOnTheNewNode(ctx, seed);
      }
      assertHistoryAndReceipt(postgres, seed);

      rollbackOptimization(postgres);
      assertDurable(postgres, seed, false);

      try (ConfigurableApplicationContext ctx = start(postgres)) {
        assertHistoryAndReceipt(postgres, seed);
        assertThat(banGeneration(postgres)).isZero();
        JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
        assertThat(
                jdbc.queryForObject(
                    "SELECT stars FROM repository WHERE id=?", Integer.class, seed.repositoryId()))
            .isEqualTo(91);
      }
    } finally {
      postgres.stop();
    }
  }

  private static void finishOnTheNewNode(ConfigurableApplicationContext ctx, Seed seed) {
    AssignmentRecovery recovery = ctx.getBean(AssignmentRecovery.class);
    CollectorResultIngestion ingestion = ctx.getBean(CollectorResultIngestion.class);
    JsonMapper json = ctx.getBean(JsonMapper.class);
    JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
    AssignmentRecovery.Reassigned moved =
        recovery.reassign(seed.jobId(), seed.attemptId(), "node-b");
    assertThat(moved.changed()).isTrue();
    assertThat(moved.reason()).isEqualTo("REASSIGNED");
    JobRequest current =
        json.readValue(
            jdbc.queryForObject(
                "SELECT payload::text FROM collector_dispatch WHERE attempt_id=?",
                String.class,
                moved.attemptId()),
            JobRequest.class);
    assertThat(ingestion.apply("node-b", result(current, 91)).outcome()).isEqualTo("APPLIED");
    ResultDelivery late = result(json.readValue(seed.payload(), JobRequest.class), 7);
    assertThat(ingestion.apply("node-a", late).outcome()).isEqualTo("IGNORED");
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, seed.repositoryId()))
        .isEqualTo(91);
  }

  private static void assertHistoryAndReceipt(PostgreSQLContainer postgres, Seed seed)
      throws Exception {
    try (Connection connection = open(postgres)) {
      assertThat(
              queryLong(
                  connection,
                  "SELECT stars FROM repository_daily_stats WHERE repository_id="
                      + seed.repositoryId()
                      + " AND stat_date=DATE '2020-01-01'"))
          .isEqualTo(41L);
      assertThat(
              queryLong(
                  connection,
                  "SELECT count(*) FROM collector_result_receipt WHERE outcome='APPLIED'"))
          .isEqualTo(1L);
      assertThat(
              queryLong(
                  connection,
                  "SELECT count(*) FROM collector_result_receipt WHERE outcome='IGNORED'"))
          .isEqualTo(1L);
      assertThat(queryLong(connection, "SELECT count(*) FROM collection_history_mapping"))
          .isEqualTo(1L);
      assertThat(queryLong(connection, "SELECT count(*) FROM owner_admin")).isEqualTo(1L);
    }
  }

  private static void assertDurable(PostgreSQLContainer postgres, Seed seed, boolean optimized)
      throws Exception {
    try (Connection connection = open(postgres)) {
      assertThat(
              queryLong(
                  connection, "SELECT count(*) FROM app_users WHERE display_name='IT40 Owner'"))
          .isEqualTo(1L);
      assertThat(queryLong(connection, "SELECT count(*) FROM user_roles WHERE role='ADMIN'"))
          .isEqualTo(1L);
      assertThat(queryLong(connection, "SELECT count(*) FROM owner_admin")).isEqualTo(1L);
      assertThat(
              queryLong(
                  connection,
                  "SELECT stars FROM repository_daily_stats WHERE stat_date=DATE '2020-01-01'"))
          .isEqualTo(41L);
      assertThat(
              queryLong(
                  connection,
                  "SELECT remaining FROM github_budget WHERE identity_key='github:user:it40' AND resource='core'"))
          .isEqualTo(123L);
      assertThat(
              queryLong(
                  connection,
                  "SELECT count(*) FROM github_budget WHERE identity_key='github:user:it40' AND cooldown_until=TIMESTAMPTZ '2026-06-01 00:00:00+00'"))
          .isEqualTo(1L);
      assertThat(
              queryLong(
                  connection,
                  "SELECT count(*) FROM collection_task WHERE public_id='" + seed.jobId() + "'"))
          .isEqualTo(1L);
      boolean hasBanGeneration =
          queryLong(
                  connection,
                  "SELECT count(*) FROM information_schema.columns WHERE table_name='github_budget' AND column_name='ban_generation'")
              == 1L;
      assertThat(hasBanGeneration).isEqualTo(optimized);
      if (optimized) {
        assertThat(
                queryLong(
                    connection,
                    "SELECT ban_generation FROM github_budget WHERE identity_key='github:user:it40' AND resource='core'"))
            .isZero();
      }
    }
  }

  private static long banGeneration(PostgreSQLContainer postgres) throws Exception {
    try (Connection connection = open(postgres)) {
      return queryLong(
          connection,
          "SELECT ban_generation FROM github_budget WHERE identity_key='github:user:it40' AND resource='core'");
    }
  }

  private static Seed seedPreMigration(PostgreSQLContainer postgres) throws Exception {
    UUID requestId = UUID.randomUUID();
    UUID jobId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    String payload =
        "{"
            + "\"schemaVersion\":2,"
            + "\"requestId\":\""
            + requestId
            + "\","
            + "\"jobId\":\""
            + jobId
            + "\","
            + "\"attemptId\":\""
            + attemptId
            + "\","
            + "\"type\":\"STATS\","
            + "\"repository\":{\"githubId\":\"880040\",\"owner\":\"it40-owner\",\"name\":\"it40-repo\"},"
            + "\"businessDate\":\"2026-04-01\","
            + "\"configurationRevision\":1,"
            + "\"parameters\":{\"publicOnly\":false},"
            + "\"destinationRef\":\"rgm-results\","
            + "\"deadlineAt\":\"2026-12-17T18:00:00Z\""
            + "}";
    try (Connection connection = open(postgres)) {
      connection.setAutoCommit(false);
      long ownerId =
          insertReturning(
              connection,
              "INSERT INTO github_owner(github_id,login,owner_type) VALUES (880041,'it40-owner','USER') RETURNING id");
      long repositoryId =
          insertReturning(
              connection,
              "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,watchers,tracking_enabled) VALUES (880040,"
                  + ownerId
                  + ",'it40-repo','it40-owner/it40-repo','PUBLIC',3,true) RETURNING id");
      exec(
          connection,
          "INSERT INTO repository_daily_stats(repository_id,stat_date,stars,watchers,forks,open_issues) VALUES ("
              + repositoryId
              + ", DATE '2020-01-01', 41, 7, 2, 0)");
      long userId =
          insertReturning(
              connection,
              "INSERT INTO app_users(oidc_issuer,oidc_sub,display_name) VALUES ('mock','it40-owner','IT40 Owner') RETURNING id");
      exec(connection, "INSERT INTO user_roles(user_id,role) VALUES (" + userId + ",'ADMIN')");
      exec(
          connection,
          "INSERT INTO owner_admin(user_id,owner_id) VALUES (" + userId + "," + ownerId + ")");
      exec(
          connection,
          "INSERT INTO github_budget(identity_key,resource,remaining,reset_at,next_request_at,cooldown_until) VALUES ('github:user:it40','core',123, TIMESTAMPTZ '2026-06-02 00:00:00+00', TIMESTAMPTZ '2026-06-01 00:00:00+00', TIMESTAMPTZ '2026-06-01 00:00:00+00')");
      long nodeId =
          insertReturning(
              connection,
              "INSERT INTO collector_node(node_key,pool,endpoint,enabled) VALUES ('node-a','default','https://node-a.example',true) RETURNING id");
      long requestRow =
          insertReturning(
              connection,
              "INSERT INTO collection_request(public_id,repository_id,trigger_type,trigger_key,business_date,state) VALUES ('"
                  + requestId
                  + "',"
                  + repositoryId
                  + ",'MANUAL','it40-"
                  + requestId
                  + "', DATE '2026-04-01','ACTIVE') RETURNING id");
      long taskRow =
          insertReturning(
              connection,
              "INSERT INTO collection_task(public_id,request_id,repository_id,task_type,target_key,parameters,configuration_snapshot,configuration_revision,current_attempt_id,state) VALUES ('"
                  + jobId
                  + "',"
                  + requestRow
                  + ","
                  + repositoryId
                  + ",'STATS','stats','{\"publicOnly\":false}'::jsonb,'{}'::jsonb,1,'"
                  + attemptId
                  + "','ACCEPTED') RETURNING id");
      exec(
          connection,
          "INSERT INTO collection_attempt(public_id,task_id,attempt_no,node_id,state,assigned_at) VALUES ('"
              + attemptId
              + "',"
              + taskRow
              + ",1,"
              + nodeId
              + ",'ASSIGNED', clock_timestamp()-interval '10 minutes')");
      try (PreparedStatement dispatch =
          connection.prepareStatement(
              "INSERT INTO collector_dispatch(attempt_id,endpoint,payload,deadline_at,state,locked_by,locked_until) VALUES (?::uuid,'https://node-a.example',?::jsonb, TIMESTAMPTZ '2026-12-17 18:00:00+00','SENDING','node-a', clock_timestamp()+interval '30 minutes')")) {
        dispatch.setString(1, attemptId.toString());
        dispatch.setString(2, payload);
        dispatch.executeUpdate();
      }
      connection.commit();
      return new Seed(repositoryId, jobId, attemptId, payload);
    }
  }

  private static ConfigurableApplicationContext start(PostgreSQLContainer postgres) {
    Map<String, Object> override = new LinkedHashMap<>();
    override.put("spring.datasource.url", postgres.getJdbcUrl());
    override.put("spring.datasource.username", postgres.getUsername());
    override.put("spring.datasource.password", postgres.getPassword());
    override.put("spring.datasource.hikari.maximum-pool-size", "3");
    override.put("spring.datasource.hikari.minimum-idle", "0");
    override.put("spring.task.scheduling.enabled", "false");
    override.put("spring.liquibase.enabled", "true");
    override.put("server.port", "0");
    override.put("management.server.port", "-1");
    override.put("auth.provider", "mock");
    override.put("auth.production", "false");
    override.put("app.timezone", "UTC");
    override.put("collection.workers", "0");
    override.put("search.workers", "0");
    override.put("collection.planner.from", "00:00");
    override.put("collection.planner.to", "23:59");
    override.put("rgm.orchestration.enabled", "true");
    override.put("rgm.orchestration.allow-http", "true");
    override.put("rgm.credentials.enabled", "true");
    override.put("rgm.credentials.active-key-id", "test");
    override.put(
        "rgm.credentials.encryption-keys.test", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
    override.put("rgm.orchestration.nodes[0].key", "node-a");
    override.put("rgm.orchestration.nodes[0].pool", "default");
    override.put("rgm.orchestration.nodes[0].endpoint", "https://node-a.example");
    override.put("rgm.orchestration.nodes[0].enabled", "true");
    override.put(
        "rgm.orchestration.nodes[0].resolve-token", "node-a-resolution-service-token-012345");
    override.put("rgm.orchestration.nodes[1].key", "node-b");
    override.put("rgm.orchestration.nodes[1].pool", "default");
    override.put("rgm.orchestration.nodes[1].endpoint", "https://node-b.example");
    override.put("rgm.orchestration.nodes[1].enabled", "true");
    override.put(
        "rgm.orchestration.nodes[1].resolve-token", "node-b-resolution-service-token-012345");
    return new SpringApplicationBuilder(RepoGrowthMonitorApplication.class)
        .initializers(context ->
            context
                .getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource("it40", override)))
        .run();
  }

  private static ResultDelivery result(JobRequest job, int stars) {
    RepositoryObservation repository =
        new RepositoryObservation(
            "880040",
            "it40-repo",
            "it40-owner/it40-repo",
            null,
            false,
            "public",
            "main",
            "Java",
            false,
            false,
            stars,
            7L,
            2L,
            0L,
            "https://github.com/it40-owner/it40-repo",
            null,
            null,
            null,
            new OwnerObservation("880041", "it40-owner", "User", null, null),
            List.of(),
            null,
            null);
    Snapshot snapshot =
        new Snapshot(
            Instant.parse("2026-04-01T00:00:00Z"),
            true,
            Map.of(
                Metric.STARS,
                (long) stars,
                Metric.WATCHERS,
                7L,
                Metric.FORKS,
                2L,
                Metric.CONTRIBUTORS,
                0L),
            List.of(),
            List.<TrafficDay>of(),
            List.<SourceObservation>of(),
            List.of(),
            null,
            null,
            repository,
            List.of(),
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            null,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            0,
            List.of(),
            (LanguageBytesObservation) null,
            null);
    return new ResultDelivery(
        CollectorProtocol.VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        job.jobId(),
        job.attemptId(),
        job.type(),
        "880040",
        JobState.SUCCEEDED,
        snapshot,
        null);
  }

  private static void migrate(PostgreSQLContainer postgres, String changelog) throws Exception {
    try (Connection connection = open(postgres)) {
      Database database =
          DatabaseFactory.getInstance()
              .findCorrectDatabaseImplementation(new JdbcConnection(connection));
      try (Liquibase liquibase =
          new Liquibase(changelog, new ClassLoaderResourceAccessor(), database)) {
        liquibase.update(new Contexts());
      }
    }
  }

  private static void rollbackOptimization(PostgreSQLContainer postgres) throws Exception {
    try (Connection connection = open(postgres)) {
      Database database =
          DatabaseFactory.getInstance()
              .findCorrectDatabaseImplementation(new JdbcConnection(connection));
      try (Liquibase liquibase =
          new Liquibase(OPTIMIZATION, new ClassLoaderResourceAccessor(), database)) {
        liquibase.rollback(1, "");
      }
    }
  }

  private static Connection open(PostgreSQLContainer postgres) throws Exception {
    return DriverManager.getConnection(
        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
  }

  private static void exec(Connection connection, String sql) throws Exception {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.executeUpdate();
    }
  }

  private static long insertReturning(Connection connection, String sql) throws Exception {
    try (PreparedStatement statement = connection.prepareStatement(sql);
        ResultSet rows = statement.executeQuery()) {
      rows.next();
      return rows.getLong(1);
    }
  }

  private static long queryLong(Connection connection, String sql) throws Exception {
    try (PreparedStatement statement = connection.prepareStatement(sql);
        ResultSet rows = statement.executeQuery()) {
      rows.next();
      return rows.getLong(1);
    }
  }

  private record Seed(long repositoryId, UUID jobId, UUID attemptId, String payload) {}
}
