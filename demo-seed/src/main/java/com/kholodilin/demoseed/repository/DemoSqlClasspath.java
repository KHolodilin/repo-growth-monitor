package com.kholodilin.demoseed.repository;

import java.util.Objects;
import org.springframework.core.io.support.ResourcePatternResolver;

/**
 * Classpath path helpers for demo SQL fixtures. Join only — path clean/normalize lives in {@link
 * DemoSqlScriptScanner}.
 */
final class DemoSqlClasspath {

  private DemoSqlClasspath() {}

  /** {@code classpath*:&lt;dir&gt;/*.sql} (dir already cleaned by scanner). */
  static String classpathSqlGlob(String dir) {
    return ResourcePatternResolver.CLASSPATH_ALL_URL_PREFIX + join(dir, "*.sql");
  }

  /** Classpath child under a directory ({@code dir/fileName}). */
  static String classpathChild(String dir, String fileName) {
    return join(dir, Objects.requireNonNull(fileName, "fileName"));
  }

  private static String join(String dir, String name) {
    Objects.requireNonNull(dir, "dir");
    if (dir.endsWith("/")) {
      return dir + name;
    }
    return dir + "/" + name;
  }
}
