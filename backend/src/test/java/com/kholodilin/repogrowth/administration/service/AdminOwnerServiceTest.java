package com.kholodilin.repogrowth.administration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class AdminOwnerServiceTest {

  @Test
  void prefersConfiguredMockAdminOwner() {
    JdbcClient jdbc = mock(JdbcClient.class);
    AdminOwnerService service = new AdminOwnerService(jdbc, "northstar");
    assertThat(service.ownerLogin()).contains("northstar");
    assertThat(service.adminRepositoriesPath()).isEqualTo("/admin/owners/northstar/repositories");
  }

  @Test
  void fallsBackToMostTrackedOwnerFromDatabase() {
    JdbcClient jdbc = mock(JdbcClient.class);
    JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    JdbcClient.MappedQuerySpec<String> query = mock(JdbcClient.MappedQuerySpec.class);
    when(jdbc.sql(anyString())).thenReturn(statement);
    when(statement.query(String.class)).thenReturn(query);
    when(query.list()).thenReturn(List.of("KHolodilin", "other"));
    AdminOwnerService service = new AdminOwnerService(jdbc, " ");
    assertThat(service.ownerLogin()).contains("KHolodilin");
  }

  @Test
  void emptyInstallLeavesOwnerUnknown() {
    JdbcClient jdbc = mock(JdbcClient.class);
    JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    JdbcClient.MappedQuerySpec<String> query = mock(JdbcClient.MappedQuerySpec.class);
    when(jdbc.sql(anyString())).thenReturn(statement);
    when(statement.query(String.class)).thenReturn(query);
    when(query.list()).thenReturn(List.of());
    AdminOwnerService service = new AdminOwnerService(jdbc, "");
    assertThat(service.ownerLogin()).isEmpty();
    assertThat(service.adminRepositoriesPath()).isEqualTo("/admin/repositories");
  }
}
