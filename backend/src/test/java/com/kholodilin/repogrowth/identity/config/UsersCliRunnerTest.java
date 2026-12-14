package com.kholodilin.repogrowth.identity.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.service.UsersCli;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class UsersCliRunnerTest {

  @Test
  void defaultsToFailureUntilRunAndPropagatesCliExitCode() {
    UsersCli cli = mock(UsersCli.class);
    UsersCliRunner runner = new UsersCliRunner(cli);
    assertThat(runner.getExitCode()).isEqualTo(1);

    when(cli.run(org.mockito.ArgumentMatchers.any())).thenReturn(0);

    runner.run(new DefaultApplicationArguments("users", "list"));
    assertThat(runner.getExitCode()).isZero();
  }

  @Test
  void propagatesUsageFailureExitCode() {
    UsersCli cli = mock(UsersCli.class);
    when(cli.run(org.mockito.ArgumentMatchers.any())).thenReturn(2);
    UsersCliRunner runner = new UsersCliRunner(cli);
    runner.run(new DefaultApplicationArguments("users"));
    assertThat(runner.getExitCode()).isEqualTo(2);
  }
}
