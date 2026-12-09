package com.kholodilin.repogrowth.identity.config;

import lombok.RequiredArgsConstructor;
import com.kholodilin.repogrowth.identity.service.OwnerAdminService;
import com.kholodilin.repogrowth.identity.service.UserAccountService;
import com.kholodilin.repogrowth.identity.service.UsersCli;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Profile("cli")
@Component
@RequiredArgsConstructor
public class UsersCliRunner implements ApplicationRunner, ExitCodeGenerator {

  private final UserAccountService users;
  private final OwnerAdminService ownerAdmins;
  private int code = 1;

  @Override
  public void run(ApplicationArguments args) {
    code = new UsersCli(users, ownerAdmins).run(args.getSourceArgs());
  }

  @Override
  public int getExitCode() {
    return code;
  }
}
