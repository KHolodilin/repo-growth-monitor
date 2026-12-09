package com.kholodilin.demoseed.repository;

import java.util.Objects;
import org.springframework.core.io.support.ResourcePatternResolver;

/**
 * Joins demo-seed classpath dir + name for {@link DemoSqlScriptScanner}. No {@code cleanPath} /
 * normalize here — that stays only in {@link DemoSqlScriptScanner#list}.
 */
final class DemoClasspathPaths {

  private DemoClasspathPaths() {}

  /** {@code classpath*:&lt;dir&gt;/*.sql} (dir already cleaned by {@link DemoSqlScriptScanner}). */
  static String classpathSqlGlob(String dir) {
    return ResourcePatternResolver.CLASSPATH_ALL_URL_PREFIX + join(dir, "*.sql");
  }

  /** Full classpath location {@code dir/fileName} under a cleaned directory. */
  static String classpathChild(String dir, String fileName) {
    return join(dir, Objects.requireNonNull(fileName, "fileName"));
  }

  private static String join(String dir, String name) {
    Objects.requireNonNull(dir, "dir");
    return dir + "/" + name;
  }
}
