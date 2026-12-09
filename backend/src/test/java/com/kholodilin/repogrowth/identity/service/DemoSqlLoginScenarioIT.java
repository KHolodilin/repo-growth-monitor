package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.repogrowth.support.DemoSeedTestSupport;
import com.kholodilin.repogrowth.support.AbstractPostgresTest;
import java.sql.Connection;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/**
 * SQL-backed mock login scenarios after ui seed: blocked refusal and newcomer remains absent from
 * {@code app_users} until first login.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DemoSqlLoginScenarioIT extends AbstractPostgresTest {

  static final LocalDate BASE_DATE = LocalDate.of(2026, 3, 9);

  @Autowired DataSource dataSource;
  @Autowired JdbcClient jdbc;
  @Autowired MockUserCatalog catalog;
  @Autowired UserAccountService users;
  @Autowired MockMvc mvc;

  @BeforeEach
  void seedUi() throws Exception {
    wipeRepositoryData(jdbc);
    jdbc.sql("DELETE FROM demo_mock_login WHERE username LIKE 'gen-user-%'").update();
    try (Connection connection = dataSource.getConnection()) {
      DemoSeedTestSupport.service(connection).load(DemoSeedSettings.ui(BASE_DATE));
    }
    catalog.reload();
  }

  @Test
  void blockedLoginIsRefusedAndNewcomerHasNoAppUserAfterSync() throws Exception {
    assertThat(catalog.find("blocked").orElseThrow().enabled()).isFalse();
    assertThat(catalog.find("newcomer").orElseThrow().legacyIdentity()).isNull();

    catalog.syncMissingUsers();

    assertThat(users.findByIssuerAndSub(MockUserCatalog.ISSUER, "newcomer")).isEmpty();
    assertThat(
            jdbc.sql(
                    """
                    SELECT count(*) FROM app_users
                    WHERE oidc_issuer = 'mock' AND oidc_sub = 'newcomer'
                    """)
                .query(Long.class)
                .single())
        .isZero();

    // Form login refuses blocked (enabled=false in demo_mock_login).
    mvc.perform(
            post("/login").param("username", "blocked").param("password", "blocked").with(csrf()))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/login?error"));

    // Canonical admin still works from the same SQL catalog.
    mvc.perform(post("/login").param("username", "admin").param("password", "admin").with(csrf()))
        .andExpect(status().is3xxRedirection());
  }
}
