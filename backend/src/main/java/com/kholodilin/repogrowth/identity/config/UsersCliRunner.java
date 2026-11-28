package com.kholodilin.repogrowth.identity.config;

import com.kholodilin.repogrowth.identity.service.UsersCli;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Profile("cli")
@Component
class UsersCliRunner implements ApplicationRunner, ExitCodeGenerator {

  private final UserAccountService users;
  private int code = 1;

  UsersCliRunner(UserAccountService users) {
    this.users = users;
  }

  @Override
  public void run(ApplicationArguments args) {
    code = new UsersCli(users).run(args.getSourceArgs());
  }

  @Override
  public int getExitCode() {
    return code;
  }
}
