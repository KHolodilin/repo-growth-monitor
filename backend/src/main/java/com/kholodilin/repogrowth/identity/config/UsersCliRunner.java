package com.kholodilin.repogrowth.identity.config;

import com.kholodilin.repogrowth.identity.service.UsersCli;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Profile("cli")
@Component
@RequiredArgsConstructor
public class UsersCliRunner implements ApplicationRunner, ExitCodeGenerator {

  private final UsersCli usersCli;
  private int code = 1;

  @Override
  public void run(ApplicationArguments args) {
    code = usersCli.run(args.getSourceArgs());
  }

  @Override
  public int getExitCode() {
    return code;
  }
}
