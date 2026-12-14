package com.kholodilin.repogrowth.identity.service;

import com.kholodilin.repogrowth.identity.model.AppRole;
import com.kholodilin.repogrowth.identity.model.AppUser;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Profile("cli")
@Service
public final class UsersCli {

  private final UserAccountService users;
  private final OwnerAdminService ownerAdmins;

  /** Test seam when owner-admin commands are out of scope. */
  UsersCli(UserAccountService users) {
    this(users, null);
  }

  public UsersCli(UserAccountService users, OwnerAdminService ownerAdmins) {
    this.users = users;
    this.ownerAdmins = ownerAdmins;
  }

  public int run(String[] args) {
    if (args.length < 2) {
      printUsage();
      return 2;
    }
    String command = args[1].trim().toLowerCase(Locale.ROOT);
    return switch (command) {
      case "list" -> list();
      case "grant-admin" -> mutateAdmin(args, true);
      case "revoke-admin" -> mutateAdmin(args, false);
      case "grant-owner-admin" -> mutateOwnerAdmin(args, true);
      case "revoke-owner-admin" -> mutateOwnerAdmin(args, false);
      default -> {
        System.err.println("Unknown users command: " + args[1]);
        printUsage();
        yield 2;
      }
    };
  }

  private int list() {
    System.out.printf(
        "%-8s %-24s %-32s %-8s %-16s %s%n", "ID", "DISPLAY", "SUB", "ENABLED", "ROLES", "ISSUER");
    for (AppUser user : users.list()) {
      String roles = user.roles().stream().map(AppRole::name).collect(Collectors.joining(","));
      System.out.printf(
          "%-8d %-24s %-32s %-8s %-16s %s%n",
          user.id(),
          truncate(user.displayName(), 24),
          truncate(user.oidcSub(), 32),
          user.enabled(),
          roles,
          user.oidcIssuer());
    }
    return 0;
  }

  private int mutateAdmin(String[] args, boolean grant) {
    Long userId = parseLongFlag(args, "--user-id");
    if (userId == null) {
      printUsage();
      return 2;
    }
    try {
      AppUser user = grant ? users.grantAdmin(userId) : users.revokeAdmin(userId);
      System.out.printf(
          "%s ADMIN for user %d (%s). Roles: %s%n",
          grant ? "Granted" : "Revoked",
          user.id(),
          user.displayName(),
          user.roles().stream().map(AppRole::name).collect(Collectors.joining(",")));
      return 0;
    } catch (IllegalArgumentException ex) {
      System.err.println(ex.getMessage());
      return 1;
    }
  }

  private int mutateOwnerAdmin(String[] args, boolean grant) {
    if (ownerAdmins == null) {
      System.err.println("Owner-admin commands are unavailable in this process");
      return 1;
    }
    Long userId = parseLongFlag(args, "--user-id");
    Long ownerId = parseLongFlag(args, "--owner-id");
    String ownerLogin = parseStringFlag(args, "--owner-login");
    if (userId == null || (ownerId == null && (ownerLogin == null || ownerLogin.isBlank()))) {
      printUsage();
      return 2;
    }
    try {
      long resolvedOwnerId = ownerId != null ? ownerId : requireOwnerId(ownerLogin);
      return applyOwnerAdmin(grant, userId, resolvedOwnerId);
    } catch (IllegalArgumentException ex) {
      System.err.println(ex.getMessage());
      return 1;
    }
  }

  private int applyOwnerAdmin(boolean grant, long userId, long ownerId) {
    if (grant) {
      ownerAdmins.grant(userId, ownerId);
      System.out.printf("Granted owner-admin for user %d on owner %d%n", userId, ownerId);
      return 0;
    }
    boolean removed = ownerAdmins.revoke(userId, ownerId);
    if (!removed) {
      System.err.println("Owner-admin assignment not found");
      return 1;
    }
    System.out.printf("Revoked owner-admin for user %d on owner %d%n", userId, ownerId);
    return 0;
  }

  private long requireOwnerId(String ownerLogin) {
    Optional<Long> id = ownerAdmins.findOwnerIdByLogin(ownerLogin);
    return id.orElseThrow(() -> new IllegalArgumentException("Owner not found: " + ownerLogin));
  }

  private static Long parseLongFlag(String[] args, String flag) {
    for (int i = 2; i < args.length; i++) {
      if (flag.equals(args[i]) && i + 1 < args.length) {
        try {
          return Long.parseLong(args[i + 1]);
        } catch (NumberFormatException ex) {
          System.err.println("Invalid " + flag + ": " + args[i + 1]);
          return null;
        }
      }
    }
    if ("--user-id".equals(flag)) {
      System.err.println("Missing --user-id");
    }
    return null;
  }

  private static String parseStringFlag(String[] args, String flag) {
    for (int i = 2; i < args.length; i++) {
      if (flag.equals(args[i]) && i + 1 < args.length) {
        return args[i + 1];
      }
    }
    return null;
  }

  private static void printUsage() {
    System.err.println("Usage:");
    System.err.println("  users list");
    System.err.println("  users grant-admin --user-id <id>");
    System.err.println("  users revoke-admin --user-id <id>");
    System.err.println(
        "  users grant-owner-admin --user-id <id> (--owner-id <id> | --owner-login <login>)");
    System.err.println(
        "  users revoke-owner-admin --user-id <id> (--owner-id <id> | --owner-login <login>)");
  }

  private static String truncate(String value, int max) {
    if (value == null) {
      return "";
    }
    return value.length() <= max ? value : value.substring(0, max - 1) + "…";
  }
}
