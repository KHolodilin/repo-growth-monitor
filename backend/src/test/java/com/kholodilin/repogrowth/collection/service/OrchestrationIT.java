package com.kholodilin.repogrowth.collection.service;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.collector.contracts.CollectorProtocol.JobAccepted;
import com.kholodilin.collector.contracts.CollectorProtocol.JobState;
import com.kholodilin.repogrowth.collection.configuration.CollectorHttpClientConfiguration;
import com.kholodilin.repogrowth.collection.integration.CollectorNodeClient;
import com.kholodilin.repogrowth.collection.integration.CollectorTransport;
import com.kholodilin.repogrowth.collection.model.DispatchClaim;
import com.kholodilin.repogrowth.collection.model.DispatchError;
import com.kholodilin.repogrowth.collection.model.OrchestrationSettings;
import com.kholodilin.repogrowth.collection.repository.DispatchRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.security.*;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.SecurityAuthorities;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.orchestration.allow-http=true",
      "rgm.orchestration.retry-delay=1ms",
      "collector.search.rank-sort=stars"
    })
@AutoConfigureMockMvc
class OrchestrationIT extends AbstractPostgresTest {
  static WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort());

  static {
    server.start();
  }

  @DynamicPropertySource
  static void nodes(DynamicPropertyRegistry registry) {
    registry.add("rgm.orchestration.nodes[0].key", () -> "node-a");
    registry.add("rgm.orchestration.nodes[0].pool", () -> "default");
    registry.add("rgm.orchestration.nodes[0].endpoint", server::baseUrl);
    registry.add("rgm.orchestration.nodes[0].enabled", () -> "true");
    registry.add("rgm.orchestration.nodes[0].service-token", () -> "service-test-secret");
    registry.add("rgm.orchestration.nodes[1].key", () -> "node-b");
    registry.add("rgm.orchestration.nodes[1].pool", () -> "default");
    registry.add("rgm.orchestration.nodes[1].endpoint", () -> server.baseUrl() + "/b");
    registry.add("rgm.orchestration.nodes[1].enabled", () -> "true");
    registry.add(
        "rgm.orchestration.nodes[1].service-token", () -> "node-b-service-token-012345678901234");
  }

  @AfterAll
  static void stopServer() {
    server.stop();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired JdbcClient jdbcClient;
  @Autowired CollectionRequestService service;
  @Autowired DispatchRepository dispatch;
  @Autowired CollectorDispatcher dispatcher;
  @Autowired CollectorTransport transport;
  @Autowired JsonMapper json;
  @Autowired MockMvc mvc;
  @Autowired UserAccountService users;
  @Autowired MockUserCatalog catalog;
  @Autowired OwnerAdminService ownerAdmins;
  @Autowired ApplicationContext context;
  @Autowired DailyPlanner daily;
  @Autowired CollectionPlanner legacy;
  @Autowired SearchPlanner legacySearch;
  @Autowired TopicPlanner legacyTopic;
  @Autowired PlatformTransactionManager tm;
  long repositoryId;
  LocalDate day = LocalDate.of(2026, 11, 8);

  @BeforeEach
  void seed() {
    server.resetAll();
    jdbc.execute(
        "TRUNCATE collection_history_mapping,collector_snapshot_header,idempotency_records,collection_request_command,collector_result_receipt,collector_dispatch,collection_attempt,collection_task,collection_request,collector_node RESTART IDENTITY");
    wipeRepositoryData(jdbcClient);
    long owner =
        jdbc.queryForObject(
            "INSERT INTO github_owner(github_id,login,owner_type) VALUES (101,'KHolodilin','USER') RETURNING id",
            Long.class);
    repositoryId =
        jdbc.queryForObject(
            "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled,language) VALUES (202,?,'repo-growth-monitor','KHolodilin/repo-growth-monitor','PUBLIC',true,'Java') RETURNING id",
            Long.class,
            owner);
    jdbc.update("INSERT INTO repository_topics VALUES (?,'spring')", repositoryId);
    jdbc.update(
        "INSERT INTO search_query(repository_id,name,query,enabled,result_limit) VALUES (?,'primary','spring stars:>10',true,50),(?,'disabled','unused',false,50)",
        repositoryId,
        repositoryId);
    jdbc.update(
        "INSERT INTO collection_run(repository_id,business_date,status,planned_jobs) VALUES (?,'2020-01-01','SUCCESS',5)",
        repositoryId);
    catalog.syncMissingUsers();
    AppUser admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();
    ownerAdmins.grant(admin.id(), owner);
  }

  @Test
  void explicitSearchAndTopicCommandsDispatchFrozenTargets() {
    long queryId =
        jdbc.queryForObject(
            "SELECT id FROM search_query WHERE repository_id=? AND enabled",
            Long.class,
            repositoryId);
    assertThat(service.searchCommand(queryId, day).taskIds()).isNotEmpty();
    assertThat(service.searchAllCommand(repositoryId, day).taskIds()).isNotEmpty();
    assertThatThrownBy(() -> service.searchCommand(-1, day)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.searchAllCommand(repositoryId + 99, day))
        .isInstanceOf(Exception.class);
    service.manual(repositoryId, day);
    long watchId =
        jdbc.queryForObject(
            "SELECT id FROM topic_watch WHERE repository_id=? AND enabled LIMIT 1",
            Long.class,
            repositoryId);
    assertThat(service.topicCommand(watchId, day).taskIds()).isNotEmpty();
    assertThat(service.topicsCommand(repositoryId, "all", day).taskIds()).isNotEmpty();
    assertThat(service.topicsCommand(repositoryId, "language", day).taskIds()).isNotEmpty();
    assertThatThrownBy(() -> service.topicsCommand(repositoryId, "nope", day))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> service.topicCommand(-1, day)).isInstanceOf(ApiException.class);
  }

  @Test
  void invocationExpandsAndFreezesEveryConcreteTarget() {
    var created = service.manual(repositoryId, day);
    assertThat(created.taskIds())
        .hasSize(9); // six repository, one query, two topic/language watches
    assertThat(count("collection_attempt")).isEqualTo(9);
    assertThat(count("collector_dispatch")).isEqualTo(9);
    var first = dispatch.claim("sender", Duration.ofSeconds(30)).orElseThrow();
    assertThat(json.readValue(first.requestJson(), JobRequest.class).repository())
        .isEqualTo(new RepositoryTarget("202", "KHolodilin", "repo-growth-monitor"));
    assertThat(first.requestId()).isEqualTo(created.requestId());
    String before =
        jdbc.queryForObject(
            "SELECT configuration_snapshot::text FROM collection_task WHERE task_type='SEARCH_QUERY'",
            String.class);
    jdbc.update("UPDATE search_query SET query='changed' WHERE enabled");
    assertThat(service.manual(repositoryId, day).requestId()).isEqualTo(created.requestId());
    assertThat(
            jdbc.queryForObject(
                "SELECT configuration_snapshot::text FROM collection_task WHERE task_type='SEARCH_QUERY'",
                String.class))
        .isEqualTo(before);
    assertThat(jdbc.queryForObject("SELECT status FROM collection_run", String.class))
        .isEqualTo("SUCCESS");
    assertThat(count("collection_run")).isEqualTo(1);
    assertThat(count("collection_job")).isZero();
    assertThat(count("search_run")).isZero();
    assertThat(count("topic_run")).isZero();
  }

  @Test
  void manualAndScheduleCoalesceConcurrentlyAndScheduledKeySurvivesCompletion() throws Exception {
    try (var pool = Executors.newFixedThreadPool(6)) {
      List<Callable<UUID>> work = new ArrayList<>();
      for (int i = 0; i < 12; i++) work.add(() -> service.manual(repositoryId, day).requestId());
      Set<UUID> ids = new HashSet<>();
      for (var future : pool.invokeAll(work)) ids.add(future.get());
      assertThat(ids).hasSize(1);
      assertThat(count("collection_request")).isEqualTo(1);
    }
    service.scheduled(day, "09:00");
    assertThat(count("collection_request")).isEqualTo(1);
    jdbc.update("UPDATE collection_request SET state='SUCCEEDED'");
    service.scheduled(day, "09:00");
    assertThat(count("collection_request")).isEqualTo(2);
    jdbc.update("UPDATE collection_request SET state='SUCCEEDED'");
    service.scheduled(day, "09:00");
    assertThat(count("collection_request")).isEqualTo(2);
    assertThat(service.manual(repositoryId, day).coalesced()).isFalse();
    assertThat(count("collection_request")).isEqualTo(3);
  }

  @Test
  void searchRepairForPriorDayKeepsItsOwnBusinessDateWhileTodayIsActive() {
    var active = service.manual(repositoryId, day);
    LocalDate prior = day.minusDays(1);
    long queryId =
        jdbc.queryForObject(
            "SELECT id FROM search_query WHERE repository_id=? AND enabled",
            Long.class,
            repositoryId);
    jdbc.update(
        """
        INSERT INTO search_run(search_query_id,repository_id,business_date,status,snapshot_at,total_count,tracked_repository_position,sort_mode)
        VALUES (?,?,?,'SUCCESS',clock_timestamp(),10,1,'stars'),
               (?,?,?,'SUCCESS',clock_timestamp(),10,2,'best_match')
        """,
        queryId,
        repositoryId,
        prior.minusDays(1),
        queryId,
        repositoryId,
        prior);
    var repair = service.searchAllCommand(repositoryId, day);
    assertThat(repair.requestId()).isEqualTo(active.requestId());
    assertThat(count("collection_request")).isEqualTo(1);
    String targetKey =
        jdbc.queryForObject(
            """
            SELECT target_key FROM collection_task
            WHERE request_id=(SELECT id FROM collection_request WHERE public_id=?)
              AND task_type='SEARCH_QUERY' AND target_key LIKE ?
            ORDER BY id DESC LIMIT 1
            """,
            String.class,
            active.requestId(),
            "query:" + queryId + "@%");
    assertThat(targetKey).isEqualTo("query:" + queryId + "@" + prior);
    String payloadDate =
        jdbc.queryForObject(
            """
            SELECT d.payload->>'businessDate' FROM collector_dispatch d
            JOIN collection_attempt a ON a.public_id=d.attempt_id
            JOIN collection_task t ON t.id=a.task_id
            WHERE t.request_id=(SELECT id FROM collection_request WHERE public_id=?)
              AND t.target_key=?
            """,
            String.class,
            active.requestId(),
            targetKey);
    assertThat(payloadDate).isEqualTo(prior.toString());
  }

  @Test
  void creationFailureRollsBackInvocationTasksNodesAndOutbox() {
    jdbc.update("UPDATE search_query SET result_limit=101 WHERE enabled");
    assertThatThrownBy(() -> service.manual(repositoryId, day))
        .isInstanceOf(IllegalArgumentException.class);
    for (String table :
        List.of(
            "collection_request",
            "collection_task",
            "collection_attempt",
            "collector_dispatch",
            "collector_node")) assertThat(count(table)).isZero();
    assertThat(count("collection_run")).isEqualTo(1);
    assertThatThrownBy(() -> service.manual(-1, day)).hasMessageContaining("Repository not found");
  }

  /** IT05-shaped: lost acceptance is reconciled by attempt id and identical payload re-dispatch. */
  @Test
  void lostAcceptanceIsResentWithIdenticalAttemptAndPayload() {
    service.manual(repositoryId, day);
    var original = dispatch.claim("crashed-sender", Duration.ofSeconds(30)).orElseThrow();
    accept(json.readValue(original.requestJson(), JobRequest.class));
    transport.send(original); // Response received, sender crashes before durable ACK.
    jdbc.update(
        "UPDATE collector_dispatch SET locked_until=clock_timestamp()-interval '1 second' WHERE id=?",
        original.id());
    // Other pending tasks should not obscure expired assignment in this test.
    jdbc.update(
        "UPDATE collector_dispatch SET next_attempt_at=clock_timestamp()+interval '1 day' WHERE id<>?",
        original.id());
    assertThat(dispatcher.dispatchOne()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collector_dispatch WHERE id=?", String.class, original.id()))
        .isEqualTo("ACKED");
    server.verify(
        2,
        postRequestedFor(urlEqualTo("/internal/v1/jobs"))
            .withHeader("Idempotency-Key", equalTo(original.attemptId().toString()))
            .withHeader("Authorization", equalTo("Bearer service-test-secret")));
    var requests = server.findAll(postRequestedFor(urlEqualTo("/internal/v1/jobs")));
    assertThat(requests.get(0).getBodyAsString()).isEqualTo(requests.get(1).getBodyAsString());
    assertThat(
            dispatch.acknowledge(
                original,
                new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
                    original.jobId(), original.attemptId(), UUID.randomUUID(), Instant.now())))
        .isFalse();
  }

  @Test
  void callbackBeforeAckDoesNotDowngradeCompletedState() {
    service.manual(repositoryId, day);
    var claim = dispatch.claim("sender", Duration.ofSeconds(30)).orElseThrow();
    jdbc.update(
        "UPDATE collection_attempt SET state='SUCCEEDED',completed_at=clock_timestamp() WHERE public_id=?",
        claim.attemptId());
    jdbc.update(
        "UPDATE collection_task SET state='SUCCEEDED',completed_at=clock_timestamp() WHERE public_id=?",
        claim.jobId());
    var accepted =
        new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
            claim.jobId(), claim.attemptId(), UUID.randomUUID(), Instant.now());
    assertThat(
            dispatch.acknowledge(
                claim,
                new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
                    accepted.jobId(),
                    accepted.attemptId(),
                    accepted.collectorJobId(),
                    accepted.acceptedAt())))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collection_attempt WHERE public_id=?",
                String.class,
                claim.attemptId()))
        .isEqualTo("SUCCEEDED");
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collection_task WHERE public_id=?", String.class, claim.jobId()))
        .isEqualTo("SUCCEEDED");
  }

  @Test
  void retryableAndPermanentDispatchErrorsAreDurable() {
    service.manual(repositoryId, day);
    server.stubFor(
        com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(aResponse().withStatus(503)));
    dispatcher.dispatchOne();
    assertThat(countState("RETRY")).isEqualTo(1);
    server.stubFor(
        com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(aResponse().withStatus(401)));
    dispatcher.dispatchOne();
    assertThat(countState("BLOCKED")).isEqualTo(1);
    jdbc.update(
        "UPDATE collector_dispatch SET state='READY',deadline_at=clock_timestamp()-interval '1 second',payload=jsonb_set(payload,'{deadlineAt}',to_jsonb('2000-01-01T00:00:00Z'::text)) WHERE state<>'BLOCKED'");
    for (int i = 0; i < 7; i++) dispatcher.dispatchOne();
    assertThat(countState("EXPIRED")).isEqualTo(7);
  }

  @Test
  void claimConcurrencyFencesAndRejectsMismatchedAcknowledgment() throws Exception {
    service.manual(repositoryId, day);
    try (var pool = Executors.newFixedThreadPool(4)) {
      List<Callable<Optional<DispatchClaim>>> work = new ArrayList<>();
      for (int i = 0; i < 12; i++)
        work.add(() -> dispatch.claim(UUID.randomUUID().toString(), Duration.ofSeconds(30)));
      Set<Long> ids = new HashSet<>();
      for (var future : pool.invokeAll(work))
        future.get().ifPresent(c -> assertThat(ids.add(c.id())).isTrue());
      assertThat(ids).hasSize(9);
    }
    assertThat(dispatcher.dispatchOne()).isFalse();
    jdbc.update("UPDATE collector_dispatch SET locked_until=clock_timestamp()-interval '1 second'");
    var claim = dispatch.claim("recovered", Duration.ofSeconds(30)).orElseThrow();
    assertThatThrownBy(() ->
            dispatch.acknowledge(
                claim,
                new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
                    UUID.randomUUID(), claim.attemptId(), UUID.randomUUID(), Instant.now())))
        .hasMessageContaining("identity mismatch");
    assertThat(dispatch.failed(claim, DispatchError.TRANSPORT, true, Duration.ofSeconds(5)))
        .isTrue();
    assertThat(dispatch.failed(claim, DispatchError.TRANSPORT, true, Duration.ofSeconds(5)))
        .isFalse();
    assertThatThrownBy(() -> new TransactionTemplate(tm).execute(s -> dispatcher.dispatchOne()))
        .hasMessageContaining("outside a transaction");
  }

  @Test
  void schedulerUsesNewServiceAndLegacyPathsAreBlocked() {
    daily.planNow(false);
    assertThat(count("collection_request")).isEqualTo(1);
    assertThat(count("collection_run")).isEqualTo(1);
    assertThatThrownBy(() -> legacy.planAll(day))
        .hasMessageContaining("Collector orchestration is required");
    assertThatThrownBy(() -> legacySearch.planAll(day))
        .hasMessageContaining("Collector orchestration is required");
    assertThatThrownBy(() -> legacyTopic.planAll(day))
        .hasMessageContaining("Collector orchestration is required");
  }

  @Test
  void resourcePostRequiresSessionRoleAndCsrfAndReturnsCommittedIds() throws Exception {
    String url = "/api/v1/repositories/" + repositoryId + "/collections";
    mvc.perform(post(url).header("Idempotency-Key", "manual-test").with(csrf()))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post(url).header("Idempotency-Key", "manual-test").with(asUser("user")).with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(post(url).header("Idempotency-Key", "manual-test").with(asUser("admin")))
        .andExpect(status().isForbidden());
    assertThat(count("collection_request")).isZero();
    mvc.perform(
            post(url).header("Idempotency-Key", "manual-test").with(asUser("admin")).with(csrf()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.requestId").isString())
        .andExpect(jsonPath("$.taskIds.length()").value(9));
    assertThat(count("collector_dispatch")).isEqualTo(9);
    mvc.perform(
            post("/api/v1/admin/repositories/" + repositoryId + "/collect")
                .with(asUser("admin"))
                .with(csrf()))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/api/v1/admin/repositories/" + repositoryId + "/collections")
                .header("Idempotency-Key", "legacy-alias")
                .with(asUser("admin"))
                .with(csrf()))
        .andExpect(status().isNotFound());
    assertThat(count("collection_job")).isZero();
  }

  @Test
  void redirectsAreNotFollowed() {
    service.manual(repositoryId, day);
    server.stubFor(
        com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(
                aResponse()
                    .withStatus(307)
                    .withHeader("Location", server.baseUrl() + "/untrusted")));
    dispatcher.dispatchOne();
    assertThat(countState("BLOCKED")).isEqualTo(1);
    server.verify(0, anyRequestedFor(urlEqualTo("/untrusted")));
  }

  @Test
  void senderFailureRollsBackAckAndDoesNotLeakAnOpenTransaction() {
    service.manual(repositoryId, day);
    var claim = dispatch.claim("sender", Duration.ofSeconds(30)).orElseThrow();
    jdbc.execute(
        "CREATE FUNCTION reject_dispatch_ack() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.state='ACKED' THEN RAISE EXCEPTION 'test crash'; END IF; RETURN NEW; END $$");
    jdbc.execute(
        "CREATE TRIGGER dispatch_ack_crash BEFORE UPDATE ON collector_dispatch FOR EACH ROW EXECUTE FUNCTION reject_dispatch_ack()");
    try {
      assertThatThrownBy(() ->
              dispatch.acknowledge(
                  claim,
                  new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
                      claim.jobId(), claim.attemptId(), UUID.randomUUID(), Instant.now())))
          .isInstanceOf(RuntimeException.class);
      assertThat(
              jdbc.queryForObject(
                  "SELECT state FROM collection_attempt WHERE public_id=?",
                  String.class,
                  claim.attemptId()))
          .isEqualTo("ASSIGNED");
      assertThat(
              jdbc.queryForObject(
                  "SELECT state FROM collection_task WHERE public_id=?",
                  String.class,
                  claim.jobId()))
          .isEqualTo("READY");
    } finally {
      jdbc.execute("DROP TRIGGER dispatch_ack_crash ON collector_dispatch");
      jdbc.execute("DROP FUNCTION reject_dispatch_ack()");
    }
  }

  @Autowired AssignmentRecovery recovery;
  @Autowired LegacyCollectionRunFinalizer legacyRuns;

  @Test
  void concurrentReassignmentCreatesOneNewAttemptAndFencesLateAcceptance() throws Exception {
    var created = service.manual(repositoryId, day);
    UUID job = created.taskIds().getFirst();
    UUID original =
        jdbc.queryForObject(
            "SELECT current_attempt_id FROM collection_task WHERE public_id=?", UUID.class, job);
    var claim = dispatch.claim("old-sender", Duration.ofSeconds(30)).orElseThrow();
    jdbc.update(
        "UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes' WHERE public_id=?",
        original);
    try (var pool = Executors.newFixedThreadPool(6)) {
      List<Callable<AssignmentRecovery.Reassigned>> tasks = new ArrayList<>();
      for (int i = 0; i < 12; i++) tasks.add(() -> recovery.reassign(job, original, "node-b"));
      int changed = 0;
      for (var result : pool.invokeAll(tasks)) if (result.get().changed()) changed++;
      assertThat(changed).isEqualTo(1);
    }
    UUID current =
        jdbc.queryForObject(
            "SELECT current_attempt_id FROM collection_task WHERE public_id=?", UUID.class, job);
    assertThat(current).isNotEqualTo(original);
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collection_attempt WHERE public_id=?", String.class, original))
        .isEqualTo("SUPERSEDED");
    assertThat(
            dispatch.acknowledge(
                claim,
                new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
                    job, original, UUID.randomUUID(), Instant.now())))
        .isFalse();
    JobRequest moved =
        json.readValue(
            jdbc.queryForObject(
                "SELECT payload::text FROM collector_dispatch WHERE attempt_id=?",
                String.class,
                current),
            JobRequest.class);
    assertThat(moved.jobId()).isEqualTo(job);
    assertThat(moved.requestId()).isEqualTo(created.requestId());
    assertThat(moved.attemptId()).isEqualTo(current);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM collection_attempt WHERE task_id=(SELECT id FROM collection_task WHERE public_id=?) AND state='ASSIGNED'",
                Long.class,
                job))
        .isEqualTo(1);
  }

  @Test
  void reassignmentPolicyAndDispatchFailureLeaveOriginalAssignmentIntact() {
    var created = service.manual(repositoryId, day);
    UUID job = created.taskIds().getFirst();
    UUID original =
        jdbc.queryForObject(
            "SELECT current_attempt_id FROM collection_task WHERE public_id=?", UUID.class, job);
    assertThat(recovery.reassign(job, original, "node-b").reason()).isEqualTo("TOO_RECENT");
    jdbc.update(
        "UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes' WHERE public_id=?",
        original);
    jdbc.execute(
        "CREATE FUNCTION fail_reassignment() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'test crash'; END $$");
    jdbc.execute(
        "CREATE TRIGGER reassignment_crash BEFORE INSERT ON collector_dispatch FOR EACH ROW EXECUTE FUNCTION fail_reassignment()");
    try {
      assertThatThrownBy(() -> recovery.reassign(job, original, "node-b"))
          .isInstanceOf(RuntimeException.class);
      assertThat(
              jdbc.queryForObject(
                  "SELECT current_attempt_id FROM collection_task WHERE public_id=?",
                  UUID.class,
                  job))
          .isEqualTo(original);
      assertThat(
              jdbc.queryForObject(
                  "SELECT state FROM collection_attempt WHERE public_id=?", String.class, original))
          .isEqualTo("ASSIGNED");
    } finally {
      jdbc.execute("DROP TRIGGER reassignment_crash ON collector_dispatch");
      jdbc.execute("DROP FUNCTION fail_reassignment()");
    }
    assertThat(recovery.reassign(job, original, "node-b").changed()).isTrue();
  }

  void accept(JobRequest job) {
    var accepted =
        new JobAccepted(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            job.jobId(),
            job.attemptId(),
            JobState.ACCEPTED,
            Instant.now());
    server.stubFor(
        com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/internal/v1/jobs"))
            .willReturn(
                aResponse()
                    .withStatus(201)
                    .withHeader("Content-Type", "application/json")
                    .withBody(json.writeValueAsString(accepted))));
  }

  long count(String table) {
    return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
  }

  long countState(String state) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM collector_dispatch WHERE state=?", Long.class, state);
  }

  RequestPostProcessor asUser(String sub) {
    AppUser user = users.findByIssuerAndSub(MockUserCatalog.ISSUER, sub).orElseThrow();
    return authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            new AppUserPrincipal(user.id(), user.displayName()),
            null,
            SecurityAuthorities.from(user)));
  }

  @Test
  void nodeStatusClientUsesConfiguredAuthenticationAndNeverFollowsRedirects() {
    var client =
        CollectorNodeClient.forTests(
            context.getBean(OrchestrationSettings.class),
            CollectorHttpClientConfiguration.noRedirect(
                java.time.Duration.ofSeconds(2), java.time.Duration.ofSeconds(5)),
            json);
    server.stubFor(
        get(urlEqualTo("/internal/v1/status"))
            .willReturn(
                okJson("{\"schemaVersion\":2,\"accepting\":true,\"executionEnabled\":true}")));
    assertThat(client.ready("node-a", server.baseUrl())).isTrue();
    server.verify(
        getRequestedFor(urlEqualTo("/internal/v1/status"))
            .withHeader("Authorization", equalTo("Bearer service-test-secret")));
    server.stubFor(
        get(urlEqualTo("/internal/v1/status"))
            .willReturn(
                aResponse().withStatus(307).withHeader("Location", server.baseUrl() + "/leak")));
    assertThatThrownBy(() -> client.ready("node-a", server.baseUrl()))
        .hasMessageContaining("unavailable");
    server.verify(0, anyRequestedFor(urlEqualTo("/leak")));
    assertThatThrownBy(() -> client.ready("node-a", server.baseUrl() + "/other"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void reassignmentLimitTerminatesTaskInsteadOfLoopingForever() {
    var created = service.manual(repositoryId, day);
    UUID job =
        jdbc.queryForObject(
            "SELECT public_id FROM collection_task WHERE repository_id=? AND task_type='STATS'",
            UUID.class,
            repositoryId);
    UUID original =
        jdbc.queryForObject(
            "SELECT current_attempt_id FROM collection_task WHERE public_id=?", UUID.class, job);
    jdbc.update(
        "UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes',attempt_no=3 WHERE public_id=?",
        original);
    assertThat(recovery.reassign(job, original, "node-b").reason()).isEqualTo("ATTEMPT_LIMIT");
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collection_task WHERE public_id=?", String.class, job))
        .isEqualTo("FAILED");
    assertThat(
            jdbc.queryForObject(
                "SELECT last_error FROM collector_dispatch WHERE attempt_id=?",
                String.class,
                original))
        .isEqualTo("ATTEMPT_LIMIT");
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM collection_job WHERE repository_id=? AND business_date=? AND job_type='REPOSITORY_STATS'",
                String.class,
                repositoryId,
                day))
        .isEqualTo("FAILED");
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM collection_run WHERE repository_id=? AND business_date=?",
                String.class,
                repositoryId,
                day))
        .isEqualTo("RUNNING");
  }

  @Test
  void orphanRunningLegacyRunClosesWhenNoOpenTasksRemain() {
    long runId =
        jdbc.queryForObject(
            "INSERT INTO collection_run(repository_id,business_date,status,planned_jobs,successful_jobs,failed_jobs,created_at) VALUES (?,?,'RUNNING',5,1,0,clock_timestamp()-interval '1 minute') RETURNING id",
            Long.class,
            repositoryId,
            day);
    jdbc.update(
        "INSERT INTO collection_job(collection_run_id,repository_id,job_type,business_date,status,completed_at) VALUES (?,?,'TRAFFIC',?,'SUCCESS',clock_timestamp())",
        runId,
        repositoryId,
        day);
    assertThat(legacyRuns.finalizeOrphanRuns()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM collection_run WHERE id=?", String.class, runId))
        .isEqualTo("PARTIAL");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM collection_job WHERE collection_run_id=? AND status='FAILED'",
                Long.class,
                runId))
        .isEqualTo(5L);
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM collection_job WHERE collection_run_id=? AND job_type='TRAFFIC'",
                String.class,
                runId))
        .isEqualTo("SUCCESS");
  }
}
