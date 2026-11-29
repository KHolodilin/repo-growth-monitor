package com.kholodilin.repogrowth.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import java.util.Set;

/** Shared helpers for production architecture effectiveness rules. */
public final class ModulePackages {
  public static final String ROOT = "com.kholodilin.repogrowth";
  public static final Set<String> BUSINESS_MODULES =
      Set.of(
          "administration",
          "catalog",
          "collection",
          "credentials",
          "events",
          "identity",
          "search",
          "stats",
          "topics",
          "traffic");

  private ModulePackages() {}

  public static String functionalModule(JavaClass javaClass) {
    String pkg = javaClass.getPackageName();
    String prefix = ROOT + ".";
    if (!pkg.startsWith(prefix)) {
      return null;
    }
    String rest = pkg.substring(prefix.length());
    int dot = rest.indexOf('.');
    String module = dot < 0 ? rest : rest.substring(0, dot);
    return BUSINESS_MODULES.contains(module) ? module : null;
  }

  public static boolean isRepository(JavaClass javaClass) {
    return isLayer(javaClass, "repository");
  }

  public static boolean isLayer(JavaClass javaClass, String layer) {
    String pkg = javaClass.getPackageName();
    String marker = "." + layer;
    return pkg.endsWith(marker) || pkg.contains(marker + ".");
  }
}
