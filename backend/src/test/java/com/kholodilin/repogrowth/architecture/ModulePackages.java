package com.kholodilin.repogrowth.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import java.util.Set;

/**
 * Shared helpers for production architecture effectiveness rules. Unknown top-level packages are
 * not skipped: callers must treat {@link #area(JavaClass)} {@code UNKNOWN} as a violation.
 */
public final class ModulePackages {
  public static final String ROOT = "com.kholodilin.repogrowth";

  public static final Set<String> BUSINESS_MODULES =
      Set.of(
          "administration",
          "badges",
          "catalog",
          "collection",
          "credentials",
          "events",
          "identity",
          "portfolio",
          "search",
          "stats",
          "topics",
          "traffic");

  /** Technical areas that are not functional business modules. */
  public static final Set<String> TECHNICAL_AREAS = Set.of("common");

  public enum AreaKind {
    BUSINESS,
    TECHNICAL,
    ENTRYPOINT,
    UNKNOWN
  }

  public record Area(AreaKind kind, String name) {}

  private ModulePackages() {}

  /**
   * Classifies a production type. Nested types inherit the enclosing top-level package. Returns
   * {@link AreaKind#UNKNOWN} for unrecognized top-level packages (never {@code null} name with a
   * silent skip).
   */
  public static Area area(JavaClass javaClass) {
    String pkg = topLevelPackage(javaClass);
    if (pkg == null) {
      return new Area(AreaKind.UNKNOWN, "");
    }
    if (pkg.equals(ROOT)) {
      return new Area(AreaKind.ENTRYPOINT, "entrypoint");
    }
    String prefix = ROOT + ".";
    if (!pkg.startsWith(prefix)) {
      return new Area(AreaKind.UNKNOWN, pkg);
    }
    String rest = pkg.substring(prefix.length());
    int dot = rest.indexOf('.');
    String module = dot < 0 ? rest : rest.substring(0, dot);
    if (BUSINESS_MODULES.contains(module)) {
      return new Area(AreaKind.BUSINESS, module);
    }
    if (TECHNICAL_AREAS.contains(module)) {
      return new Area(AreaKind.TECHNICAL, module);
    }
    return new Area(AreaKind.UNKNOWN, module);
  }

  /** Functional business module name, or {@code null} for technical/entrypoint/unknown. */
  public static String functionalModule(JavaClass javaClass) {
    Area a = area(javaClass);
    return a.kind() == AreaKind.BUSINESS ? a.name() : null;
  }

  public static boolean isKnownProductionArea(JavaClass javaClass) {
    AreaKind kind = area(javaClass).kind();
    return kind == AreaKind.BUSINESS || kind == AreaKind.TECHNICAL || kind == AreaKind.ENTRYPOINT;
  }

  public static boolean isRepository(JavaClass javaClass) {
    return isLayer(javaClass, "repository");
  }

  public static boolean isLayer(JavaClass javaClass, String layer) {
    String pkg = javaClass.getPackageName();
    String marker = "." + layer;
    return pkg.endsWith(marker) || pkg.contains(marker + ".");
  }

  /**
   * Agreed production layers under a functional or technical area. Entrypoint has no layer segment.
   */
  public static boolean hasAgreedLayer(JavaClass javaClass) {
    Area a = area(javaClass);
    if (a.kind() == AreaKind.ENTRYPOINT) {
      return javaClass.getSimpleName().equals("RepoGrowthMonitorApplication");
    }
    if (a.kind() == AreaKind.UNKNOWN) {
      return false;
    }
    if (javaClass.getSimpleName().equals("package-info")) {
      return true;
    }
    String pkg = javaClass.getPackageName();
    String areaRoot = ROOT + "." + a.name();
    if (pkg.equals(areaRoot)) {
      // No layer segment directly under the area (forbidden except package-info).
      return false;
    }
    return isLayer(javaClass, "controller")
        || isLayer(javaClass, "service")
        || isLayer(javaClass, "repository")
        || isLayer(javaClass, "model")
        || isLayer(javaClass, "configuration")
        || isLayer(javaClass, "config")
        || isLayer(javaClass, "integration")
        || isLayer(javaClass, "security")
        || isLayer(javaClass, "logging")
        || isLayer(javaClass, "util")
        || (a.name().equals("common") && pkg.startsWith(ROOT + ".common.api"))
        || (a.name().equals("common") && pkg.startsWith(ROOT + ".common.util"));
  }

  private static String topLevelPackage(JavaClass javaClass) {
    JavaClass current = javaClass;
    while (current.getEnclosingClass().isPresent()) {
      current = current.getEnclosingClass().get();
    }
    return current.getPackageName();
  }
}
