package com.kholodilin.repogrowth.credentials.service;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.kholodilin.collector.contracts.CollectorProtocol;
import com.kholodilin.collector.contracts.CollectorProtocol.*;
import com.kholodilin.repogrowth.collection.service.CollectionRequestService;
import com.kholodilin.repogrowth.collection.service.SharedGitHubBudget;
import com.kholodilin.repogrowth.credentials.controller.CredentialController;
import com.kholodilin.repogrowth.identity.security.*;
import com.kholodilin.repogrowth.identity.security.AppUserPrincipal;
import com.kholodilin.repogrowth.identity.security.SecurityAuthorities;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
    properties = {
      "rgm.orchestration.enabled=true",
      "rgm.credentials.enabled=true",
      "rgm.credentials.active-key-id=test",
      "rgm.credentials.encryption-keys.test=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
      "rgm.orchestration.nodes[0].key=node-a",
      "rgm.orchestration.nodes[0].pool=default",
      "rgm.orchestration.nodes[0].endpoint=https://node-a.example",
      "rgm.orchestration.nodes[0].enabled=true",
      "rgm.orchestration.nodes[0].resolve-token=" + CredentialVaultIT.NODE_A,
      "rgm.orchestration.nodes[1].key=node-b",
      "rgm.orchestration.nodes[1].pool=default",
      "rgm.orchestration.nodes[1].endpoint=https://node-b.example",
      "rgm.orchestration.nodes[1].enabled=true",
      "rgm.orchestration.nodes[1].resolve-token=" + CredentialVaultIT.NODE_B
    })
@AutoConfigureMockMvc
class CredentialVaultIT extends AbstractPostgresTest {
  static final String NODE_A = "node-a-resolution-service-token-012345",
      NODE_B = "node-b-resolution-service-token-012345";
  @Autowired JdbcTemplate jdbc;
  @Autowired JdbcClient jdbcClient;
  @Autowired CredentialVault vault;
  @Autowired CollectionRequestService requests;
  @Autowired MockMvc mvc;
  @Autowired JsonMapper json;
  @Autowired UserAccountService users;
  @Autowired MockUserCatalog catalog;
  @Autowired OwnerAdminService ownerAdmins;
  long repositoryId;
  long ownerId;
  AuthorizationScope scope;

  @BeforeEach
  void setup() {
    jdbc.execute(
        "TRUNCATE collector_node_health,collection_history_mapping,collector_snapshot_header,github_budget_receipt,github_request_permit,github_budget,github_credential_version,github_credential,repository_credential,collection_request_command,idempotency_records,collector_result_receipt,collector_dispatch,collection_attempt,collection_task,collection_request,collector_node RESTART IDENTITY");
    wipeRepositoryData(jdbcClient);
    catalog.syncMissingUsers();
    ownerId =
        jdbc.queryForObject(
            "INSERT INTO github_owner(github_id,login,owner_type) VALUES (101,'KHolodilin','USER') RETURNING id",
            Long.class);
    repositoryId =
        jdbc.queryForObject(
            "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled) VALUES (202,?,'repo-growth-monitor','KHolodilin/repo-growth-monitor','PUBLIC',true) RETURNING id",
            Long.class,
            ownerId);
    var admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();
    ownerAdmins.grant(admin.id(), ownerId);
    vault.rotate("github-main", "github-secret-v1", null, "github:user:101");
    scope = vault.bind(repositoryId, "github-main");
  }

  /** Monitor status probes skip dispatches that are still in the sender queue. */
  void ackPosted(JobRequest job) {
    jdbc.update(
        "UPDATE collector_dispatch SET state='ACKED',locked_by=NULL,locked_until=NULL,acknowledged_at=coalesce(acknowledged_at,clock_timestamp()) WHERE attempt_id=?",
        job.attemptId());
  }

  JobRequest task() {
    requests.manual(repositoryId, LocalDate.now());
    return json.readValue(
        jdbc.queryForObject(
            "SELECT payload::text FROM collector_dispatch ORDER BY id LIMIT 1", String.class),
        JobRequest.class);
  }

  CredentialRequest credentialRequest(JobRequest job) {
    return new CredentialRequest(CollectorProtocol.VERSION, job.jobId(), job.attemptId());
  }

  String resolve(CredentialRequest request, String token, int expected) throws Exception {
    return mvc.perform(
            post("/internal/v1/credentials/resolve")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(json.writeValueAsString(request)))
        .andExpect(status().is(expected))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  RequestPostProcessor user(String name) {
    var user = users.findByIssuerAndSub(MockUserCatalog.ISSUER, name).orElseThrow();
    return authentication(
        UsernamePasswordAuthenticationToken.authenticated(
            new AppUserPrincipal(user.id(), user.displayName()),
            null,
            SecurityAuthorities.from(user)));
  }

  @Test
  void credentialsAreEncryptedAndOnlyAssignedNodeCanResolveCurrentContext() throws Exception {
    var job = task();
    assertThat(job.authorization()).isEqualTo(scope);
    var lease = json.readValue(resolve(credentialRequest(job), NODE_A, 200), CredentialLease.class);
    assertThat(lease.token()).isEqualTo("github-secret-v1");
    assertThat(lease.authorizationContext()).isEqualTo(scope.context());
    assertThat(lease.cacheValidUntil()).isBeforeOrEqualTo(job.deadlineAt());
    assertThat(
            jdbc.queryForObject(
                "SELECT to_jsonb(v)::text FROM github_credential_version v", String.class))
        .doesNotContain("github-secret-v1");
    assertThat(
            jdbc.queryForObject(
                "SELECT string_agg(payload::text,' ') FROM collector_dispatch", String.class))
        .doesNotContain("github-secret-v1");
    assertThat(
            jdbc.queryForObject(
                "SELECT string_agg(configuration_snapshot::text,' ') FROM collection_task",
                String.class))
        .doesNotContain("github-secret-v1");
    resolve(credentialRequest(job), NODE_B, 403);
    resolve(
        new CredentialRequest(CollectorProtocol.VERSION, UUID.randomUUID(), job.attemptId()),
        NODE_A,
        403);
    mvc.perform(
            post("/internal/v1/credentials/resolve")
                .header("Authorization", "Bearer " + NODE_A)
                .contentType("application/json")
                .content(json.writeValueAsString(credentialRequest(job))))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"));
  }

  @Test
  void invalidServiceCredentialsAndProductSessionsCannotReadSecrets() throws Exception {
    var job = task();
    resolve(credentialRequest(job), "bad-token", 401);
    mvc.perform(
            post("/internal/v1/credentials/resolve")
                .with(user("admin"))
                .with(csrf())
                .contentType("application/json")
                .content(json.writeValueAsString(credentialRequest(job))))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/internal/v1/credentials/resolve")
                .contentType("application/json")
                .content("not-json"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void rotationIsVersionedAndExpiryRevocationAndRebindingDenyOldAssignments() throws Exception {
    var job = task();
    var first = vault.resolve("node-a", credentialRequest(job));
    Instant expiry = Instant.now().plusSeconds(60);
    assertThat(vault.rotate("github-main", "github-secret-v2", expiry).version()).isEqualTo(2);
    var next = vault.resolve("node-a", credentialRequest(job));
    assertThat(next.token()).isEqualTo("github-secret-v2");
    assertThat(next.credentialVersion()).isNotEqualTo(first.credentialVersion());
    assertThat(next.cacheValidUntil()).isBeforeOrEqualTo(expiry);
    vault.revoke("github-main");
    resolve(credentialRequest(job), NODE_A, 403);
    vault.rotate("github-main", "github-secret-v3", null);
    var kept = vault.bind(repositoryId, "github-main");
    assertThat(kept.context()).isEqualTo(job.authorization().context());
    var restored = vault.resolve("node-a", credentialRequest(job));
    assertThat(restored.token()).isEqualTo("github-secret-v3");
    vault.rotate("other", "another-token", null);
    vault.bind(repositoryId, "other");
    resolve(credentialRequest(job), NODE_A, 403);
  }

  @Test
  void expiredAndSupersededAttemptsNeverResolve() throws Exception {
    var job = task();
    jdbc.update("UPDATE collector_dispatch SET deadline_at=clock_timestamp()-interval '1 second'");
    resolve(credentialRequest(job), NODE_A, 403);
    jdbc.update("UPDATE collector_dispatch SET deadline_at=clock_timestamp()+interval '1 hour'");
    jdbc.update("UPDATE collection_attempt SET state='CANCELLED'");
    resolve(credentialRequest(job), NODE_A, 403);
  }

  @Test
  void failoverBResolvesIndependentlyAndAHasNoAccessToTheNewAssignment() throws Exception {
    var original = task();
    vault.resolve("node-a", credentialRequest(original));
    UUID attempt = UUID.randomUUID();
    long node =
        jdbc.queryForObject(
            "INSERT INTO collector_node(node_key,pool,endpoint,enabled) VALUES ('node-b','spare','https://node-b.example',true) RETURNING id",
            Long.class);
    long task =
        jdbc.queryForObject(
            "SELECT id FROM collection_task WHERE public_id=?", Long.class, original.jobId());
    jdbc.update(
        "UPDATE collection_attempt SET state='CANCELLED' WHERE public_id=?", original.attemptId());
    jdbc.update(
        "INSERT INTO collection_attempt(public_id,task_id,attempt_no,node_id) VALUES (?,?,2,?)",
        attempt,
        task,
        node);
    jdbc.update("UPDATE collection_task SET current_attempt_id=? WHERE id=?", attempt, task);
    var moved =
        new JobRequest(
            CollectorProtocol.VERSION,
            original.requestId(),
            original.jobId(),
            attempt,
            original.type(),
            original.repository(),
            original.businessDate(),
            original.configurationRevision(),
            original.parameters(),
            original.destinationRef(),
            original.deadlineAt(),
            original.authorization());
    jdbc.update(
        "INSERT INTO collector_dispatch(attempt_id,endpoint,payload,deadline_at) VALUES (?,'https://node-b.example',?::jsonb,?)",
        attempt,
        json.writeValueAsString(moved),
        java.sql.Timestamp.from(moved.deadlineAt()));
    resolve(credentialRequest(original), NODE_A, 403);
    resolve(credentialRequest(moved), NODE_A, 403);
    resolve(credentialRequest(moved), NODE_B, 200);
    assertThat(vault.resolve("node-b", credentialRequest(moved)).token())
        .isEqualTo("github-secret-v1");
  }

  @Test
  void adminMutationsRequireAdminAndCsrfAndNeverReturnPlaintext() throws Exception {
    String payload =
        json.writeValueAsString(new CredentialController.Rotation("admin-token-secret", null));
    mvc.perform(
            put("/api/v1/admin/credentials/other")
                .with(user("user"))
                .with(csrf())
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isForbidden());
    mvc.perform(
            put("/api/v1/admin/credentials/other")
                .with(user("admin"))
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isForbidden());
    mvc.perform(
            put("/api/v1/admin/credentials/other")
                .with(user("admin"))
                .with(csrf())
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1))
        .andExpect(jsonPath("$.token").doesNotExist());
    mvc.perform(
            put("/api/v1/admin/repositories/" + repositoryId + "/credential")
                .with(user("admin"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"ref\":\"other\"}"))
        .andExpect(status().isOk());
    mvc.perform(delete("/api/v1/admin/credentials/other").with(user("admin")).with(csrf()))
        .andExpect(status().isNoContent());

    String ownerPayload =
        json.writeValueAsString(new CredentialController.Rotation("github_pat_owner_secret", null));
    mvc.perform(
            put("/api/v1/admin/credentials/owner-1")
                .with(user("admin"))
                .with(csrf())
                .contentType("application/json")
                .content(ownerPayload))
        .andExpect(status().isForbidden());
    mvc.perform(
            put("/api/v1/admin/credentials/user-1")
                .with(user("admin"))
                .with(csrf())
                .contentType("application/json")
                .content(ownerPayload))
        .andExpect(status().isForbidden());
    mvc.perform(delete("/api/v1/admin/credentials/owner-1").with(user("admin")).with(csrf()))
        .andExpect(status().isForbidden());
  }

  @Test
  void encryptedPayloadTamperingFailsClosedWithoutLeakingSecrets() throws Exception {
    var job = task();
    jdbc.update(
        "UPDATE github_credential_version SET ciphertext=set_byte(ciphertext,0,get_byte(ciphertext,0)#1)");
    assertThat(resolve(credentialRequest(job), NODE_A, 503)).doesNotContain("github-secret-v1");
  }

  @Autowired SharedGitHubBudget budget;

  @Test
  void sharedBudgetPersistsPacingConcurrencyAndCooldownAcrossServiceRestart() {
    var job = task();
    var assignment = credentialRequest(job);
    UUID request = UUID.randomUUID();
    var acquired =
        budget.acquire("node-a", new SharedGitHubBudget.Acquisition(request, assignment, "core"));
    assertThat(acquired.permitId()).isEqualTo(request);
    assertThat(
            budget
                .acquire("node-a", new SharedGitHubBudget.Acquisition(request, assignment, "core"))
                .permitId())
        .isEqualTo(request);
    assertThat(jdbc.queryForObject("SELECT remaining FROM github_budget", Long.class))
        .isEqualTo(2999);
    assertThat(
            budget
                .acquire(
                    "node-a",
                    new SharedGitHubBudget.Acquisition(UUID.randomUUID(), assignment, "search"))
                .permitId())
        .isNull();
    Instant retry = Instant.now().plusSeconds(600);
    assertThat(
            budget.report("node-a", new SharedGitHubBudget.Report(request, 429, 0L, retry, retry)))
        .isTrue();
    assertThat(
            budget.report("node-a", new SharedGitHubBudget.Report(request, 200, 5000L, null, null)))
        .isFalse();
    var restarted =
        new SharedGitHubBudget(
            new com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository(jdbc),
            new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(
                    jdbc.getDataSource())),
            vault,
            new com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings(
                3000, 20, 10, 1, java.time.Duration.ofSeconds(60)),
            java.time.Clock.systemUTC());
    var blocked =
        restarted.acquire(
            "node-a", new SharedGitHubBudget.Acquisition(UUID.randomUUID(), assignment, "core"));
    assertThat(blocked.permitId()).isNull();
    assertThat(blocked.retryAt()).isAfterOrEqualTo(retry);
    assertThat(
            jdbc.queryForObject(
                "SELECT remaining FROM github_budget WHERE resource='core'", Long.class))
        .isZero();
  }

  @Autowired com.kholodilin.repogrowth.collection.service.CollectorResultIngestion ingestion;
  @Autowired com.kholodilin.repogrowth.collection.service.AssignmentRecovery recovery;
  @Autowired com.kholodilin.repogrowth.collection.repository.DispatchRepository dispatch;

  JobRequest typedTask(TaskType type) {
    requests.manual(repositoryId, LocalDate.now());
    return json.readValue(
        jdbc.queryForObject(
            "SELECT d.payload::text FROM collector_dispatch d JOIN collection_task t ON t.current_attempt_id=d.attempt_id WHERE t.task_type=? ORDER BY t.id LIMIT 1",
            String.class,
            type.name()),
        JobRequest.class);
  }

  ResultDelivery result(JobRequest job, int stars) {
    java.util.List<TrafficDay> traffic =
        job.type() == TaskType.TRAFFIC
            ? java.util.List.of(new TrafficDay(LocalDate.now(), 1L, 0L, 2L, 0L))
            : java.util.List.of();
    java.util.List<SourceObservation> sources =
        job.type() == TaskType.REFERRERS
            ? java.util.List.of(new SourceObservation("example.com", null, 1, 1))
            : job.type() == TaskType.POPULAR_PATHS
                ? java.util.List.of(
                    new SourceObservation("/KHolodilin/repo-growth-monitor/issues", "Issues", 1, 1))
                : java.util.List.of();
    boolean rank = job.type() == TaskType.SEARCH_QUERY || job.type() == TaskType.TOPIC_WATCH;
    boolean needsRepository = job.type() == TaskType.STATS || job.type() == TaskType.GROWTH_EVENTS;
    LanguageBytesObservation languages =
        job.type() == TaskType.LANGUAGES
            ? new LanguageBytesObservation(List.of(new LanguageBytes("Java", 10L)))
            : null;
    RepositoryObservation repository =
        needsRepository
            ? new RepositoryObservation(
                "202",
                "repo-growth-monitor",
                "KHolodilin/repo-growth-monitor",
                null,
                false,
                "public",
                "main",
                "Java",
                false,
                false,
                stars,
                1L,
                2L,
                0L,
                "https://github.com/KHolodilin/repo-growth-monitor",
                null,
                null,
                null,
                new OwnerObservation("101", "KHolodilin", "User", null, null),
                java.util.List.of(),
                null,
                null)
            : null;
    var snapshot =
        new Snapshot(
            Instant.now(),
            true,
            java.util.Map.of(
                Metric.STARS,
                (long) stars,
                Metric.WATCHERS,
                1L,
                Metric.FORKS,
                2L,
                Metric.CONTRIBUTORS,
                0L),
            java.util.List.of(),
            traffic,
            sources,
            rank
                ? java.util.List.of(
                    new RankedRepository(
                        "202",
                        "KHolodilin/repo-growth-monitor",
                        1,
                        7,
                        2,
                        "KHolodilin",
                        "Java",
                        null,
                        null,
                        null,
                        null,
                        null,
                        true))
                : java.util.List.of(),
            rank ? 1L : null,
            rank ? 1 : null,
            repository,
            java.util.List.of(),
            null,
            null,
            null,
            null,
            false,
            false,
            false,
            null,
            java.util.List.of(),
            java.util.List.of(),
            java.util.List.of(),
            java.util.List.of(),
            null,
            rank ? Boolean.TRUE : null,
            0,
            java.util.List.of(),
            languages,
            null);
    return new ResultDelivery(
        CollectorProtocol.VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        job.jobId(),
        job.attemptId(),
        job.type(),
        "202",
        JobState.SUCCEEDED,
        snapshot,
        null);
  }

  String callback(ResultDelivery result, String token, int expected) throws Exception {
    return mvc.perform(
            post("/internal/v1/collector-results")
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(json.writeValueAsString(result)))
        .andExpect(status().is(expected))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void resultReplayConflictAndCleanupAreAtomicAndPermanent() throws Exception {
    var job = typedTask(TaskType.STATS);
    var delivered = result(job, 7);
    callback(delivered, NODE_A, 204);
    callback(delivered, NODE_A, 204);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM collector_result_receipt", Long.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
        .isEqualTo(7);
    var changed =
        new ResultDelivery(
            CollectorProtocol.VERSION,
            delivered.eventId(),
            delivered.resultId(),
            delivered.collectorJobId(),
            delivered.jobId(),
            delivered.attemptId(),
            delivered.type(),
            delivered.repositoryGithubId(),
            delivered.status(),
            result(job, 8).snapshot(),
            null);
    callback(changed, NODE_A, 409);
    jdbc.update("UPDATE idempotency_records SET expires_at=clock_timestamp()-interval '1 second'");
    new com.kholodilin.idempotency.jdbc.JdbcIdempotencyPersistenceCleanup(jdbc.getDataSource())
        .deleteExpired(Instant.now(), 100);
    callback(delivered, NODE_A, 204);
    callback(changed, NODE_A, 409);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM collector_result_receipt", Long.class))
        .isEqualTo(1);
  }

  @Test
  void callbackBeforeDispatchAckDoesNotDowngradeTask() throws Exception {
    var job = typedTask(TaskType.STATS);
    var delivered = result(job, 7);
    callback(delivered, NODE_A, 204);
    var claim = dispatch.claim("sender", Duration.ofSeconds(30)).orElseThrow();
    assertThat(
            dispatch.acknowledge(
                claim,
                new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
                    job.jobId(), job.attemptId(), delivered.collectorJobId(), Instant.now())))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collection_task WHERE public_id=?", String.class, job.jobId()))
        .isEqualTo("SUCCEEDED");
  }

  @Test
  void receiptFailureRollsBackSnapshotAndIdempotency() throws Exception {
    var job = typedTask(TaskType.STATS);
    var delivered = result(job, 7);
    jdbc.execute(
        "CREATE FUNCTION fail_receipt() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'test crash'; END $$");
    jdbc.execute(
        "CREATE TRIGGER receipt_crash BEFORE INSERT ON collector_result_receipt FOR EACH ROW EXECUTE FUNCTION fail_receipt()");
    try {
      assertThatThrownBy(() -> ingestion.apply("node-a", delivered))
          .isInstanceOf(RuntimeException.class);
      assertThat(
              jdbc.queryForObject(
                  "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
          .isZero();
      assertThat(jdbc.queryForObject("SELECT count(*) FROM collector_result_receipt", Long.class))
          .isZero();
      assertThat(jdbc.queryForObject("SELECT count(*) FROM idempotency_records", Long.class))
          .isZero();
    } finally {
      jdbc.execute("DROP TRIGGER receipt_crash ON collector_result_receipt");
      jdbc.execute("DROP FUNCTION fail_receipt()");
    }
    callback(delivered, NODE_A, 204);
  }

  @Test
  void simultaneousTaskCompletionExtendsAllLegacyHistoryFamilies() throws Exception {
    jdbc.update(
        "INSERT INTO search_query(repository_id,name,query,enabled,result_limit) VALUES (?,'rank','spring',true,50)",
        repositoryId);
    jdbc.update("UPDATE repository SET language='Java' WHERE id=?", repositoryId);
    jdbc.update("INSERT INTO repository_topics VALUES (?,'spring')", repositoryId);
    requests.manual(repositoryId, LocalDate.now());
    var jobs =
        jdbc
            .queryForList("SELECT payload::text FROM collector_dispatch ORDER BY id", String.class)
            .stream()
            .map(raw -> json.readValue(raw, JobRequest.class))
            .toList();
    assertThat(jobs).hasSize(9);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(9)) {
      java.util.List<java.util.concurrent.Callable<String>> work = new java.util.ArrayList<>();
      for (var job : jobs) work.add(() -> ingestion.apply("node-a", result(job, 7)).outcome());
      for (var future : pool.invokeAll(work)) assertThat(future.get()).isEqualTo("APPLIED");
    }
    assertThat(jdbc.queryForObject("SELECT state FROM collection_request", String.class))
        .isEqualTo("SUCCEEDED");
    assertThat(jdbc.queryForObject("SELECT count(*) FROM collection_history_mapping", Long.class))
        .isEqualTo(9);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM repository_daily_stats", Long.class))
        .isEqualTo(1);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM traffic_daily", Long.class)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM search_run WHERE status='SUCCESS'", Long.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM topic_run WHERE status='SUCCESS'", Long.class))
        .isEqualTo(2);
  }

  @Test
  void oldNodeLateCallbackIsIgnoredAfterBHasApplied() throws Exception {
    var original = typedTask(TaskType.STATS);
    var late = result(original, 7);
    jdbc.update(
        "UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes' WHERE public_id=?",
        original.attemptId());
    var moved = recovery.reassign(original.jobId(), original.attemptId(), "node-b");
    assertThat(moved.changed()).isTrue();
    callback(late, NODE_A, 204);
    assertThat(
            jdbc.queryForObject(
                "SELECT outcome FROM collector_result_receipt WHERE event_id=?",
                String.class,
                late.eventId()))
        .isEqualTo("IGNORED");
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
        .isZero();
    JobRequest current =
        json.readValue(
            jdbc.queryForObject(
                "SELECT payload::text FROM collector_dispatch WHERE attempt_id=?",
                String.class,
                moved.attemptId()),
            JobRequest.class);
    callback(result(current, 99), NODE_B, 204);
    callback(late, NODE_A, 204);
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
        .isEqualTo(99);
  }

  @Test
  void resultAuthorizationRunsBeforeReplay() throws Exception {
    var job = typedTask(TaskType.STATS);
    var delivered = result(job, 7);
    callback(delivered, NODE_A, 204);
    callback(delivered, NODE_B, 403);
    callback(delivered, "bad-token", 401);
  }

  @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;

  @Autowired com.kholodilin.repogrowth.collection.model.OrchestrationSettings orchestration;

  com.kholodilin.repogrowth.collection.integration.CollectorNodeClient nodeClient;

  com.kholodilin.repogrowth.collection.service.CollectorNodeMonitor monitor() {
    nodeClient =
        org.mockito.Mockito.mock(
            com.kholodilin.repogrowth.collection.integration.CollectorNodeClient.class);
    org.mockito.Mockito.when(
            nodeClient.ready(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString()))
        .thenReturn(true);
    var nodesDb =
        new com.kholodilin.repogrowth.collection.repository.CollectorNodeMonitorJdbcRepository(
            jdbc);
    var policy =
        new com.kholodilin.repogrowth.collection.configuration.RecoveryProperties(
                true, Duration.ofMillis(100), Duration.ZERO, Duration.ofSeconds(1), 2, 100, 3)
            .toSettings();
    org.springframework.transaction.support.TransactionTemplate tx =
        transactionManager instanceof org.springframework.transaction.support.TransactionTemplate
            ? (org.springframework.transaction.support.TransactionTemplate) transactionManager
            : new org.springframework.transaction.support.TransactionTemplate(transactionManager);
    return new com.kholodilin.repogrowth.collection.service.CollectorNodeMonitor(
        new com.kholodilin.repogrowth.collection.service.CollectorMonitorDependencies(
            nodesDb, orchestration, policy, nodeClient),
        tx,
        recovery,
        ingestion,
        new com.kholodilin.repogrowth.collection.service.CollectorAttemptReconciler(
            nodeClient, nodesDb, ingestion, policy, orchestration, recovery),
        new com.kholodilin.repogrowth.collection.service.CollectorNodeEligibilityService(
            nodesDb, policy),
        java.time.Clock.systemUTC());
  }

  void due() {
    jdbc.update(
        "UPDATE collector_node_health SET next_check_at=clock_timestamp()-interval '1 second'");
    jdbc.update("UPDATE collection_attempt SET last_checked_at=NULL");
  }

  @Test
  void lostCallbackIsRecoveredFromTerminalStatusWithoutRedispatch() {
    var job = typedTask(TaskType.STATS);
    ackPosted(job);
    var delivered = result(job, 31);
    var monitor = monitor();
    org.mockito.Mockito.when(
            nodeClient.status("node-a", "https://node-a.example", null, job.attemptId()))
        .thenReturn(
            Optional.of(
                new JobStatus(
                    CollectorProtocol.VERSION,
                    delivered.collectorJobId(),
                    job.jobId(),
                    job.attemptId(),
                    JobState.SUCCEEDED,
                    Instant.now(),
                    delivered.resultId(),
                    null)));
    org.mockito.Mockito.when(
            nodeClient.result("node-a", "https://node-a.example", delivered.collectorJobId()))
        .thenReturn(Optional.of(delivered));
    monitor.tick();
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
        .isEqualTo(31);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM collection_attempt WHERE task_id=(SELECT id FROM collection_task WHERE public_id=?)",
                Long.class,
                job.jobId()))
        .isEqualTo(1);
    org.mockito.Mockito.verify(nodeClient)
        .confirm(
            "node-a", "https://node-a.example", delivered.collectorJobId(), delivered.eventId());
  }

  @Test
  void partitionNeedsRepeatedFailuresAndRestoredMonitorFencesOldNode() {
    var job = typedTask(TaskType.STATS);
    var before =
        budget.acquire(
            "node-a",
            new SharedGitHubBudget.Acquisition(UUID.randomUUID(), credentialRequest(job), "core"));
    budget.report(
        "node-a",
        new SharedGitHubBudget.Report(
            before.permitId(), 429, 15L, null, Instant.now().plusSeconds(600)));
    jdbc.update("UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes'");
    var monitor = monitor();
    org.mockito.Mockito.when(nodeClient.ready("node-a", "https://node-a.example"))
        .thenReturn(false);
    monitor.tick();
    assertThat(
            jdbc.queryForObject(
                "SELECT current_attempt_id FROM collection_task WHERE public_id=?",
                UUID.class,
                job.jobId()))
        .isEqualTo(job.attemptId());
    due();
    monitor.tick();
    UUID moved =
        jdbc.queryForObject(
            "SELECT current_attempt_id FROM collection_task WHERE public_id=?",
            UUID.class,
            job.jobId());
    assertThat(moved).isNotEqualTo(job.attemptId());
    assertThatThrownBy(() -> vault.resolve("node-a", credentialRequest(job)))
        .isInstanceOf(RuntimeException.class);
    JobRequest next =
        json.readValue(
            jdbc.queryForObject(
                "SELECT payload::text FROM collector_dispatch WHERE attempt_id=?",
                String.class,
                moved),
            JobRequest.class);
    assertThat(vault.resolve("node-b", credentialRequest(next)).token())
        .isEqualTo("github-secret-v1");
    var restartedBudget =
        new SharedGitHubBudget(
            new com.kholodilin.repogrowth.collection.repository.GitHubBudgetJdbcRepository(jdbc),
            new org.springframework.transaction.support.TransactionTemplate(transactionManager),
            vault,
            new com.kholodilin.repogrowth.collection.model.GitHubBudgetSettings(
                3000, 20, 10, 1, java.time.Duration.ofSeconds(60)),
            java.time.Clock.systemUTC());
    assertThat(
            restartedBudget
                .acquire(
                    "node-b",
                    new SharedGitHubBudget.Acquisition(
                        UUID.randomUUID(), credentialRequest(next), "core"))
                .permitId())
        .isNull();
    assertThat(ingestion.apply("node-b", result(next, 45)).outcome()).isEqualTo("APPLIED");
    assertThat(ingestion.apply("node-a", result(job, 1)).outcome()).isEqualTo("IGNORED");
    var restartedMonitor = monitor();
    due();
    restartedMonitor.tick();
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
        .isEqualTo(45);
  }

  @Test
  void terminalButUnavailableResultDoesNotCauseAnotherCollection() {
    var job = typedTask(TaskType.STATS);
    ackPosted(job);
    var monitor = monitor();
    UUID collector = UUID.randomUUID();
    jdbc.update("UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes'");
    org.mockito.Mockito.when(
            nodeClient.status("node-a", "https://node-a.example", null, job.attemptId()))
        .thenReturn(
            Optional.of(
                new JobStatus(
                    CollectorProtocol.VERSION,
                    collector,
                    job.jobId(),
                    job.attemptId(),
                    JobState.SUCCEEDED,
                    Instant.now(),
                    UUID.randomUUID(),
                    null)));
    org.mockito.Mockito.when(nodeClient.result("node-a", "https://node-a.example", collector))
        .thenThrow(new IllegalStateException("network partition"));
    monitor.tick();
    due();
    org.mockito.Mockito.when(nodeClient.ready("node-a", "https://node-a.example"))
        .thenReturn(false);
    monitor.tick();
    due();
    monitor.tick();
    assertThat(
            jdbc.queryForObject(
                "SELECT current_attempt_id FROM collection_task WHERE public_id=?",
                UUID.class,
                job.jobId()))
        .isEqualTo(job.attemptId());
    assertThat(
            jdbc.queryForObject(
                "SELECT last_collector_state FROM collection_attempt WHERE public_id=?",
                String.class,
                job.attemptId()))
        .isEqualTo("RESULT_UNAVAILABLE");
  }

  @Test
  void lostInMemoryJobAfterResultUnavailableReassigns() {
    var job = typedTask(TaskType.STATS);
    ackPosted(job);
    var monitor = monitor();
    jdbc.update(
        "UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes', last_collector_state='RESULT_UNAVAILABLE'");
    org.mockito.Mockito.when(
            nodeClient.status(
                org.mockito.ArgumentMatchers.eq("node-a"),
                org.mockito.ArgumentMatchers.eq("https://node-a.example"),
                org.mockito.ArgumentMatchers.nullable(UUID.class),
                org.mockito.ArgumentMatchers.eq(job.attemptId())))
        .thenReturn(Optional.empty());
    due();
    monitor.tick();
    assertThat(
            jdbc.queryForObject(
                "SELECT current_attempt_id FROM collection_task WHERE public_id=?",
                UUID.class,
                job.jobId()))
        .isEqualTo(job.attemptId());
    assertThat(
            jdbc.queryForObject(
                "SELECT status_failures FROM collection_attempt WHERE public_id=?",
                Integer.class,
                job.attemptId()))
        .isEqualTo(1);
    due();
    monitor.tick();
    UUID moved =
        jdbc.queryForObject(
            "SELECT current_attempt_id FROM collection_task WHERE public_id=?",
            UUID.class,
            job.jobId());
    assertThat(moved).isNotEqualTo(job.attemptId());
  }

  @Test
  void concurrentCallbackAndFailoverHaveOneWinningAssignment() throws Exception {
    var job = typedTask(TaskType.STATS);
    jdbc.update("UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes'");
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var callback = pool.submit(() -> ingestion.apply("node-a", result(job, 17)));
      var reassignment =
          pool.submit(() -> recovery.reassign(job.jobId(), job.attemptId(), "node-b"));
      var applied = callback.get();
      var moved = reassignment.get();
      if (moved.changed()) {
        assertThat(applied.outcome()).isEqualTo("IGNORED");
        assertThat(
                jdbc.queryForObject(
                    "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
            .isZero();
      } else {
        assertThat(applied.outcome()).isEqualTo("APPLIED");
        assertThat(
                jdbc.queryForObject(
                    "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
            .isEqualTo(17);
      }
    }
  }

  @Test
  void credentialAliasesShareOnePrincipalBudget() {
    var job = task();
    vault.rotate("github-main", "github-secret-v2", null, "github:user:101");
    var grant =
        budget.acquire(
            "node-a",
            new SharedGitHubBudget.Acquisition(UUID.randomUUID(), credentialRequest(job), "core"));
    budget.report(
        "node-a",
        new SharedGitHubBudget.Report(
            grant.permitId(), 429, 0L, null, Instant.now().plusSeconds(600)));
    vault.rotate("other", "another-token", null, "github:user:101");
    vault.bind(repositoryId, "other");
    jdbc.update("UPDATE collection_request SET state='SUCCEEDED'");
    requests.manual(repositoryId, LocalDate.now());
    var next =
        json.readValue(
            jdbc.queryForObject(
                "SELECT payload::text FROM collector_dispatch ORDER BY id DESC LIMIT 1",
                String.class),
            JobRequest.class);
    assertThat(
            budget
                .acquire(
                    "node-a",
                    new SharedGitHubBudget.Acquisition(
                        UUID.randomUUID(), credentialRequest(next), "core"))
                .permitId())
        .isNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM github_budget WHERE identity_key='github:user:101'",
                Long.class))
        .isEqualTo(1);
  }

  @Test
  void durableDiscoveryExtendsCachedListAndCoalescesIntoCurrentRequest() throws Exception {
    var original = task();
    var refreshed = requests.refresh(LocalDate.now());
    assertThat(refreshed).hasSize(1);
    assertThat(refreshed.getFirst().requestId()).isEqualTo(original.requestId());
    requests.refresh(LocalDate.now());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM collection_task WHERE task_type='DISCOVER_REPOSITORIES'",
                Long.class))
        .isEqualTo(1);
    JobRequest discovery =
        json.readValue(
            jdbc.queryForObject(
                "SELECT payload::text FROM collector_dispatch d JOIN collection_task t ON t.current_attempt_id=d.attempt_id WHERE t.task_type='DISCOVER_REPOSITORIES'",
                String.class),
            JobRequest.class);
    var discovered =
        new RepositoryObservation(
            "303",
            "new-project",
            "KHolodilin/new-project",
            null,
            false,
            "public",
            "main",
            null,
            false,
            false,
            0L,
            null,
            0L,
            0L,
            null,
            null,
            null,
            null,
            new OwnerObservation("101", "KHolodilin", "User", null, null),
            List.of(),
            null,
            null);
    var snapshot =
        new Snapshot(
            Instant.now(),
            true,
            Map.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            null,
            null,
            List.of(discovered),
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
            null,
            null);
    ingestion.apply(
        "node-a",
        new ResultDelivery(
            CollectorProtocol.VERSION,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            discovery.jobId(),
            discovery.attemptId(),
            discovery.type(),
            "202",
            JobState.SUCCEEDED,
            snapshot,
            null));
    assertThat(jdbc.queryForObject("SELECT name FROM repository WHERE github_id=303", String.class))
        .isEqualTo("new-project");
    mvc.perform(post("/api/v1/admin/repositories/refresh").with(user("admin")))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/admin/repositories/refresh").with(user("admin")).with(csrf()))
        .andExpect(status().isCreated());
  }

  @Test
  void it11SupersedeBetweenClaimAndSendIgnoresLateCallback() {
    JobRequest job = typedTask(TaskType.STATS);
    jdbc.update(
        "UPDATE collector_dispatch SET next_attempt_at=clock_timestamp()+interval '1 day' WHERE attempt_id<>?",
        job.attemptId());
    var claim = dispatch.claim("it11-sender", Duration.ofSeconds(30)).orElseThrow();
    assertThat(claim.attemptId()).isEqualTo(job.attemptId());
    Integer starsBefore =
        jdbc.queryForObject("SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId);
    jdbc.update(
        "UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '10 minutes' WHERE public_id=?",
        job.attemptId());
    var moved = recovery.reassign(job.jobId(), job.attemptId(), "node-b");
    assertThat(moved.changed()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collector_dispatch WHERE attempt_id=?",
                String.class,
                job.attemptId()))
        .isEqualTo("BLOCKED");
    assertThat(
            dispatch.acknowledge(
                claim,
                new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
                    claim.jobId(), claim.attemptId(), UUID.randomUUID(), Instant.now())))
        .isFalse();
    assertThat(ingestion.apply("node-a", result(job, 77)).outcome()).isEqualTo("IGNORED");
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collection_attempt WHERE public_id=?",
                String.class,
                moved.attemptId()))
        .isEqualTo("ASSIGNED");
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collection_task WHERE public_id=?", String.class, job.jobId()))
        .isEqualTo("READY");
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
        .isEqualTo(starsBefore);
  }

  @Test
  void it37CallbackBeforeAckLostResponseAndRecoveryApplyHistoryOnce() throws Exception {
    JobRequest job = typedTask(TaskType.STATS);
    jdbc.update(
        "UPDATE collector_dispatch SET next_attempt_at=clock_timestamp()+interval '1 day' WHERE attempt_id<>?",
        job.attemptId());
    var claim = dispatch.claim("it37-sender", Duration.ofSeconds(30)).orElseThrow();
    assertThat(claim.attemptId()).isEqualTo(job.attemptId());
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collector_dispatch WHERE id=?", String.class, claim.id()))
        .isEqualTo("SENDING");
    ResultDelivery delivered = result(job, 91);
    callback(delivered, NODE_A, 204);
    callback(delivered, NODE_A, 204);
    var monitor = monitor();
    org.mockito.Mockito.when(
            nodeClient.status("node-a", "https://node-a.example", null, job.attemptId()))
        .thenReturn(
            Optional.of(
                new JobStatus(
                    CollectorProtocol.VERSION,
                    delivered.collectorJobId(),
                    job.jobId(),
                    job.attemptId(),
                    JobState.SUCCEEDED,
                    Instant.now(),
                    delivered.resultId(),
                    null)));
    org.mockito.Mockito.when(
            nodeClient.result("node-a", "https://node-a.example", delivered.collectorJobId()))
        .thenReturn(Optional.of(delivered));
    due();
    monitor.tick();
    assertThat(
            dispatch.acknowledge(
                claim,
                new com.kholodilin.repogrowth.collection.model.DispatchSendResult.Accepted(
                    claim.jobId(), claim.attemptId(), delivered.collectorJobId(), Instant.now())))
        .isTrue();
    assertThat(historyCount(job)).isEqualTo(1);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM repository_daily_stats", Long.class))
        .isEqualTo(1);
    assertThat(attemptCount(job)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
        .isEqualTo(91);
    assertThat(taskState(job)).isEqualTo("SUCCEEDED");
  }

  @Test
  void it38CancelledFailedUnavailableRetentionAndLateLease() throws Exception {
    JobRequest traffic = typedTask(TaskType.TRAFFIC);
    JobRequest languages = typedTask(TaskType.LANGUAGES);
    JobRequest stats = typedTask(TaskType.STATS);
    JobRequest referrers = typedTask(TaskType.REFERRERS);
    JobRequest growth = typedTask(TaskType.GROWTH_EVENTS);
    callback(terminal(traffic, JobState.CANCELLED), NODE_A, 204);
    callback(terminal(languages, JobState.FAILED), NODE_A, 204);
    assertThat(taskState(traffic)).isEqualTo("CANCELLED");
    assertThat(taskState(languages)).isEqualTo("FAILED");
    assertThat(attemptCount(traffic)).isEqualTo(1);
    assertThat(attemptCount(languages)).isEqualTo(1);

    ackPosted(stats);
    var monitor = monitor();
    UUID collector = UUID.randomUUID();
    jdbc.update(
        "UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '3 minutes' WHERE public_id=?",
        stats.attemptId());
    org.mockito.Mockito.when(
            nodeClient.status("node-a", "https://node-a.example", null, stats.attemptId()))
        .thenReturn(
            Optional.of(
                new JobStatus(
                    CollectorProtocol.VERSION,
                    collector,
                    stats.jobId(),
                    stats.attemptId(),
                    JobState.SUCCEEDED,
                    Instant.now(),
                    UUID.randomUUID(),
                    null)));
    org.mockito.Mockito.when(nodeClient.result("node-a", "https://node-a.example", collector))
        .thenThrow(new IllegalStateException("network partition"));
    monitor.tick();
    due();
    org.mockito.Mockito.when(nodeClient.ready("node-a", "https://node-a.example"))
        .thenReturn(false);
    monitor.tick();
    due();
    monitor.tick();
    assertThat(currentAttempt(stats)).isEqualTo(stats.attemptId());
    assertThat(
            jdbc.queryForObject(
                "SELECT last_collector_state FROM collection_attempt WHERE public_id=?",
                String.class,
                stats.attemptId()))
        .isEqualTo("RESULT_UNAVAILABLE");

    ResultDelivery referrerResult = result(referrers, 4);
    callback(referrerResult, NODE_A, 204);
    long receipts =
        jdbc.queryForObject("SELECT count(*) FROM collector_result_receipt", Long.class);
    jdbc.update("UPDATE idempotency_records SET expires_at=clock_timestamp()-interval '1 second'");
    new com.kholodilin.idempotency.jdbc.JdbcIdempotencyPersistenceCleanup(jdbc.getDataSource())
        .deleteExpired(Instant.now(), 100);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM idempotency_records", Long.class))
        .isZero();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM collector_result_receipt", Long.class))
        .isEqualTo(receipts);
    callback(referrerResult, NODE_A, 204);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM collector_result_receipt", Long.class))
        .isEqualTo(receipts);
    assertThat(historyCount(referrers)).isEqualTo(1);

    jdbc.update(
        "UPDATE collection_attempt SET assigned_at=clock_timestamp()-interval '10 minutes' WHERE public_id=?",
        growth.attemptId());
    var moved = recovery.reassign(growth.jobId(), growth.attemptId(), "node-b");
    assertThat(moved.changed()).isTrue();
    ResultDelivery late = result(growth, 77);
    callback(late, NODE_A, 204);
    assertThat(
            jdbc.queryForObject(
                "SELECT outcome FROM collector_result_receipt WHERE event_id=?",
                String.class,
                late.eventId()))
        .isEqualTo("IGNORED");
    assertThat(currentAttempt(growth)).isEqualTo(moved.attemptId());
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM collection_attempt WHERE public_id=?",
                String.class,
                moved.attemptId()))
        .isEqualTo("ASSIGNED");
    assertThat(
            jdbc.queryForObject(
                "SELECT stars FROM repository WHERE id=?", Integer.class, repositoryId))
        .isZero();
    due();
    monitor.tick();
    assertThat(currentAttempt(growth)).isEqualTo(moved.attemptId());
    assertThat(attemptCount(growth)).isEqualTo(2);
  }

  private ResultDelivery terminal(JobRequest job, JobState state) {
    return new ResultDelivery(
        CollectorProtocol.VERSION,
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        job.jobId(),
        job.attemptId(),
        job.type(),
        "202",
        state,
        null,
        new Failure(ErrorCode.SOURCE_UNAVAILABLE, false, "it38", null));
  }

  private String taskState(JobRequest job) {
    return jdbc.queryForObject(
        "SELECT state FROM collection_task WHERE public_id=?", String.class, job.jobId());
  }

  private UUID currentAttempt(JobRequest job) {
    return jdbc.queryForObject(
        "SELECT current_attempt_id FROM collection_task WHERE public_id=?",
        UUID.class,
        job.jobId());
  }

  private long attemptCount(JobRequest job) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM collection_attempt WHERE task_id=(SELECT id FROM collection_task WHERE public_id=?)",
        Long.class,
        job.jobId());
  }

  private long historyCount(JobRequest job) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM collection_history_mapping WHERE task_id=(SELECT id FROM collection_task WHERE public_id=?)",
        Long.class,
        job.jobId());
  }

  @Test
  void emptyInstallRefreshDiscoversFromTheVaultCredentialWithoutARepositoryTarget()
      throws Exception {
    jdbc.update("DELETE FROM repository_credential");
    wipeRepositoryData(jdbcClient);
    vault.rotate("github-main", "github-secret-v2", null);

    var created = requests.refresh(LocalDate.now());

    assertThat(created).hasSize(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM collection_task WHERE task_type='DISCOVER_REPOSITORIES' AND repository_id IS NULL AND credential_ref='github-main'",
                Long.class))
        .isEqualTo(1);
    JobRequest discovery =
        json.readValue(
            jdbc.queryForObject(
                "SELECT d.payload::text FROM collector_dispatch d JOIN collection_task t ON t.current_attempt_id=d.attempt_id WHERE t.task_type='DISCOVER_REPOSITORIES'",
                String.class),
            JobRequest.class);
    assertThat(discovery.type()).isEqualTo(TaskType.DISCOVER_REPOSITORIES);
    assertThat(discovery.repository()).isNull();
    assertThat(discovery.authorization()).isNotNull();
    assertThat(discovery.authorization().credentialRef()).isEqualTo("github-main");
  }

  @Autowired com.kholodilin.repogrowth.traffic.repository.TrafficJdbcRepository trafficRepository;

  @Test
  void emptySnapshotReplacesOldNonemptyCardAndHistoryKeepsItsDate() {
    var job = typedTask(TaskType.REFERRERS);
    trafficRepository.insertReferrers(
        repositoryId,
        LocalDate.now(java.time.ZoneOffset.UTC).minusDays(1),
        Instant.now().minusSeconds(86400),
        "old.example",
        7,
        4);
    var original = result(job, 7);
    var empty =
        Snapshot.of(
            Instant.now(), true, Map.of(), List.of(), List.of(), List.of(), List.of(), null, null);
    ingestion.apply(
        "node-a",
        new ResultDelivery(
            CollectorProtocol.VERSION,
            original.eventId(),
            original.resultId(),
            original.collectorJobId(),
            job.jobId(),
            job.attemptId(),
            job.type(),
            "202",
            JobState.SUCCEEDED,
            empty,
            null));
    assertThat(trafficRepository.latestReferrerSnapshot(repositoryId).rows()).isEmpty();
    assertThat(trafficRepository.latestReferrerSnapshot(repositoryId).snapshotAt()).isNotNull();
    LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
    var pivot =
        com.kholodilin.repogrowth.traffic.util.SnapshotHistoryMath.pivot(
            trafficRepository.referrerSnapshotsForDelta(repositoryId, today.minusDays(1), today),
            today.minusDays(1),
            today);
    assertThat(pivot.dates()).containsExactly(today.minusDays(1), today);
  }

  @Test
  void publishedSearchProofIsCheckedAgainAtProductIngestion() {
    jdbc.update(
        "UPDATE repository SET public_dashboard_enabled=true, public_search_enabled=true,"
            + " visibility='PUBLIC', visibility_verified_at=clock_timestamp() WHERE id=?",
        repositoryId);
    jdbc.update(
        "INSERT INTO search_query(repository_id,name,query,enabled,result_limit) VALUES (?,'public rank','spring',true,50)",
        repositoryId);
    var job = typedTask(TaskType.SEARCH_QUERY);
    assertThat(job.parameters().publicOnly()).isTrue();
    var delivered = result(job, 7);
    var snapshot = delivered.snapshot();
    var verified =
        new Snapshot(
            snapshot.observedAt(),
            snapshot.complete(),
            snapshot.metrics(),
            snapshot.contributorLogins(),
            snapshot.traffic(),
            snapshot.sources(),
            snapshot.rankings(),
            snapshot.totalResults(),
            snapshot.trackedPosition(),
            snapshot.repository(),
            snapshot.discoveredRepositories(),
            snapshot.readme(),
            snapshot.community(),
            snapshot.latestCommitAt(),
            snapshot.latestRelease(),
            snapshot.releaseFetched(),
            snapshot.securityPolicyPresent(),
            snapshot.issueTemplatePresent(),
            snapshot.socialPreview(),
            snapshot.issues(),
            snapshot.pulls(),
            snapshot.releases(),
            snapshot.contributors(),
            snapshot.readmeCommittedAt(),
            true,
            snapshot.sourceWindowPages(),
            snapshot.events(),
            null,
            null);
    ingestion.apply(
        "node-a",
        new ResultDelivery(
            CollectorProtocol.VERSION,
            delivered.eventId(),
            delivered.resultId(),
            delivered.collectorJobId(),
            delivered.jobId(),
            delivered.attemptId(),
            delivered.type(),
            delivered.repositoryGithubId(),
            delivered.status(),
            verified,
            null));
    assertThat(jdbc.queryForObject("SELECT public_scope_verified FROM search_run", Boolean.class))
        .isTrue();
  }

  @Test
  void configuredDefaultOnlyBindsUnassignedRepositoriesAndCannotBypassRevocation() {
    org.springframework.test.util.ReflectionTestUtils.setField(vault, "defaultRef", "github-main");
    try {
      jdbc.update("DELETE FROM repository_credential WHERE repository_id=?", repositoryId);
      var first = vault.scope(repositoryId);
      assertThat(first.credentialRef()).isEqualTo("github-main");
      assertThat(vault.scope(repositoryId)).isEqualTo(first);
      vault.rotate("explicit", "explicit-secret", null);
      var assigned = vault.bind(repositoryId, "explicit");
      assertThat(vault.scope(repositoryId)).isEqualTo(assigned);
      vault.revoke("explicit");
      assertThatThrownBy(() -> vault.scope(repositoryId))
          .isInstanceOf(com.kholodilin.repogrowth.common.api.ApiException.class);
      assertThat(
              jdbc.queryForObject(
                  "SELECT c.ref FROM repository_credential b JOIN github_credential c ON c.id=b.credential_id WHERE b.repository_id=?",
                  String.class,
                  repositoryId))
          .isEqualTo("explicit");
    } finally {
      org.springframework.test.util.ReflectionTestUtils.setField(vault, "defaultRef", "");
    }
  }
}
