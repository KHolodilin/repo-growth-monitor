package com.kholodilin.repogrowth.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class UsersCliRunnerTest {

  @Test
  void defaultsToFailureUntilRunAndPropagatesCliExitCode() {
    UserAccountService users = mock(UserAccountService.class);
    UsersCliRunner runner = new UsersCliRunner(users, mock(OwnerAdminService.class));
    assertThat(runner.getExitCode()).isEqualTo(1);

    when(users.list())
        .thenReturn(
            List.of(
                new AppUser(
                    1L,
                    "mock",
                    "admin",
                    "Admin",
                    true,
                    Instant.parse("2026-01-01T00:00:00Z"),
                    Instant.parse("2026-01-01T00:00:00Z"),
                    Instant.parse("2026-01-01T00:00:00Z"),
                    List.of(AppRole.USER, AppRole.ADMIN))));

    runner.run(new DefaultApplicationArguments("users", "list"));
    assertThat(runner.getExitCode()).isZero();
  }

  @Test
  void propagatesUsageFailureExitCode() {
    UsersCliRunner runner =
        new UsersCliRunner(mock(UserAccountService.class), mock(OwnerAdminService.class));
    runner.run(new DefaultApplicationArguments("users"));
    assertThat(runner.getExitCode()).isEqualTo(2);
  }
}
