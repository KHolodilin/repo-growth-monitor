package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import com.kholodilin.repogrowth.collection.service.CollectionStatusService.CollectionStatusResponse;
import com.kholodilin.repogrowth.identity.service.MockUserCatalog;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

/** IT39-shaped: collection status API reflects a partial run for manageable owners. */
@SpringBootTest
class CollectionStatusIT extends AbstractPostgresTest {

  @Autowired JdbcTemplate jdbc;
  @Autowired CollectionStatusService statusService;
  @Autowired UserAccountService users;
  @Autowired MockUserCatalog catalog;
  @Autowired OwnerAdminService ownerAdmins;

  long repositoryId;
  long ownerId;
  String ownerLogin;

  @BeforeEach
  void seed() {
    ownerLogin = "status-it-" + (System.nanoTime() % 1_000_000);
    catalog.syncMissingUsers();
    var admin = users.findByIssuerAndSub(MockUserCatalog.ISSUER, "admin").orElseThrow();
    ownerId =
        jdbc.queryForObject(
            "INSERT INTO github_owner(github_id,login,owner_type) VALUES (?,?, 'USER') RETURNING id",
            Long.class,
            940_000_000L + (System.nanoTime() % 1_000_000),
            ownerLogin);
    ownerAdmins.grant(admin.id(), ownerId);
    repositoryId =
        jdbc.queryForObject(
            "INSERT INTO repository(github_id,owner_id,name,full_name,visibility,tracking_enabled) VALUES (?,?, 'r', ?, 'PUBLIC', true) RETURNING id",
            Long.class,
            941_000_000L + (System.nanoTime() % 1_000_000),
            ownerId,
            ownerLogin + "/r");
    LocalDate day = LocalDate.of(2026, 12, 15);
    long runId =
        jdbc.queryForObject(
            """
            INSERT INTO collection_run(repository_id,business_date,status,planned_jobs,successful_jobs,failed_jobs,completed_at)
            VALUES (?,?,'PARTIAL',3,2,1,now()) RETURNING id
            """,
            Long.class,
            repositoryId,
            day);
    jdbc.update(
        """
        INSERT INTO collection_job(collection_run_id,repository_id,job_type,business_date,status)
        VALUES (?,?,'REPOSITORY_STATS',?,'SUCCESS'),(?,?,'TRAFFIC',?,'FAILED')
        """,
        runId,
        repositoryId,
        day,
        runId,
        repositoryId,
        day);
  }

  @Test
  void statusServiceReportsPartialRunForManageableOwner() {
    CollectionStatusResponse response =
        statusService.status(ownerLogin, java.util.Set.of(ownerId));
    assertThat(response.repositories())
        .anyMatch(
            row ->
                row.id() == repositoryId
                    && "PARTIAL".equals(row.collectionStatus())
                    && row.jobs().size() == 2);
  }
}