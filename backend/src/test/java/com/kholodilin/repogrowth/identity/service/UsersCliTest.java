package com.kholodilin.repogrowth.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UsersCliTest {

  private final PrintStream originalOut = System.out;
  private final PrintStream originalErr = System.err;

  @Mock UserAccountService users;
  @Mock OwnerAdminService ownerAdmins;

  @AfterEach
  void restoreStreams() {
    System.setOut(originalOut);
    System.setErr(originalErr);
  }

  @Test
  void usageAndUnknownAndBadUserId() {
    UsersCli cli = new UsersCli(users, ownerAdmins);
    assertThat(cli.run(new String[] {"users"})).isEqualTo(2);
    assertThat(cli.run(new String[] {"users", "explode"})).isEqualTo(2);
    assertThat(cli.run(new String[] {"users", "grant-admin"})).isEqualTo(2);
    assertThat(cli.run(new String[] {"users", "grant-admin", "--user-id", "x"})).isEqualTo(2);
    assertThat(cli.run(new String[] {"users", "grant-owner-admin", "--user-id", "1"})).isEqualTo(2);
  }

  @Test
  void grantAndRevokeOwnerAdmin() {
    when(ownerAdmins.findOwnerIdByLogin("northstar")).thenReturn(Optional.of(42L));
    when(ownerAdmins.revoke(1L, 42L)).thenReturn(true);
    UsersCli cli = new UsersCli(users, ownerAdmins);
    assertThat(
            cli.run(
                new String[] {
                  "users", "grant-owner-admin", "--user-id", "1", "--owner-login", "northstar"
                }))
        .isZero();
    verify(ownerAdmins).grant(1L, 42L);
    assertThat(
            cli.run(
                new String[] {"users", "revoke-owner-admin", "--user-id", "1", "--owner-id", "42"}))
        .isZero();
    verify(ownerAdmins).revoke(1L, 42L);
  }

  @Test
  void grantFailureReturnsOne() {
    when(users.grantAdmin(99L)).thenThrow(new IllegalArgumentException("User not found: 99"));
    UsersCli cli = new UsersCli(users);
    assertThat(cli.run(new String[] {"users", "grant-admin", "--user-id", "99"})).isEqualTo(1);
  }

  @Test
  void listPrintsUsers() {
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
    assertThat(new UsersCli(users).run(new String[] {"users", "list"})).isZero();
  }

  @Test
  void grantAdminPrintsRolesOnSuccess() {
    when(users.grantAdmin(7L))
        .thenReturn(
            new AppUser(
                7L,
                "issuer",
                "sub",
                "Alice",
                true,
                Instant.now(),
                Instant.now(),
                Instant.now(),
                List.of(AppRole.USER, AppRole.ADMIN)));
    ByteArrayOutputStream out = captureStdout();
    assertThat(new UsersCli(users).run(new String[] {"users", "grant-admin", "--user-id", "7"}))
        .isZero();
    assertThat(out.toString(StandardCharsets.UTF_8))
        .contains("Granted ADMIN for user 7 (Alice)")
        .contains("USER,ADMIN");
  }

  @Test
  void ownerAdminRequiresOwnerAdminsBean() {
    ByteArrayOutputStream err = captureStderr();
    assertThat(
            new UsersCli(users).run(new String[] {"users", "grant-owner-admin", "--user-id", "1"}))
        .isEqualTo(1);
    assertThat(err.toString(StandardCharsets.UTF_8))
        .contains("Owner-admin commands are unavailable");
  }

  @Test
  void revokeOwnerAdminMissingAssignmentReturnsOne() {
    when(ownerAdmins.revoke(2L, 9L)).thenReturn(false);
    ByteArrayOutputStream err = captureStderr();
    UsersCli cli = new UsersCli(users, ownerAdmins);
    assertThat(
            cli.run(
                new String[] {"users", "revoke-owner-admin", "--user-id", "2", "--owner-id", "9"}))
        .isEqualTo(1);
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("Owner-admin assignment not found");
  }

  @Test
  void parseLongFlagRejectsInvalidAndMissingValues() {
    ByteArrayOutputStream err = captureStderr();
    assertThat(new UsersCli(users).run(new String[] {"users", "grant-admin", "--user-id", "nope"}))
        .isEqualTo(2);
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("Invalid --user-id: nope");

    err.reset();
    assertThat(new UsersCli(users).run(new String[] {"users", "revoke-admin"})).isEqualTo(2);
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("Missing --user-id");
  }

  @Test
  void unknownCommandPrintsUsage() {
    ByteArrayOutputStream err = captureStderr();
    assertThat(new UsersCli(users).run(new String[] {"users", "explode"})).isEqualTo(2);
    assertThat(err.toString(StandardCharsets.UTF_8))
        .contains("Unknown users command: explode")
        .contains("users list");
  }

  @Test
  void revokeAdminAndTruncatesLongFields() {
    when(users.revokeAdmin(2L))
        .thenReturn(
            new AppUser(
                2L,
                "https://very-long-issuer.example/path",
                "sub-with-a-very-long-value-xxxxxxxx",
                null,
                true,
                Instant.now(),
                Instant.now(),
                Instant.now(),
                List.of(AppRole.USER)));
    assertThat(new UsersCli(users).run(new String[] {"users", "revoke-admin", "--user-id", "2"}))
        .isZero();

    when(users.list())
        .thenReturn(
            List.of(
                new AppUser(
                    3L,
                    "issuer",
                    "short",
                    "Name that is definitely longer than twenty four",
                    true,
                    null,
                    Instant.now(),
                    Instant.now(),
                    List.of(AppRole.USER))));
    assertThat(new UsersCli(users).run(new String[] {"users", "list"})).isZero();
  }

  private static ByteArrayOutputStream captureStdout() {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    return out;
  }

  private static ByteArrayOutputStream captureStderr() {
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    return err;
  }
}
