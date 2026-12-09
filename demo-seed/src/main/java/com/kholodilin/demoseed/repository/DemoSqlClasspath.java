package com.kholodilin.demoseed.repository;

import java.nio.file.Path;
import java.util.Objects;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.util.StringUtils;

/** Classpath path helpers for demo SQL fixtures (normalize + join without slash glue). */
final class DemoSqlClasspath {

  private DemoSqlClasspath() {}

  static String normalizeDir(String classpathDir) {
    Objects.requireNonNull(classpathDir, "fixturesDir");
    if (!StringUtils.hasText(classpathDir)) {
      throw new IllegalArgumentException("fixturesDir required");
    }
    return StringUtils.cleanPath(Path.of(classpathDir.trim()).normalize().toString());
  }

  /** {@code classpath*:&lt;dir&gt;/*.sql} via {@link Path} + {@link StringUtils#cleanPath}. */
  static String classpathSqlGlob(String dir) {
    String relative = StringUtils.cleanPath(Path.of(dir, "*.sql").toString());
    return ResourcePatternResolver.CLASSPATH_ALL_URL_PREFIX + relative;
  }

  /** Classpath child under a directory via {@link Path} + {@link StringUtils#cleanPath}. */
  static String classpathChild(String dir, String fileName) {
    return StringUtils.cleanPath(
        Path.of(dir, Objects.requireNonNull(fileName, "fileName")).toString());
  }
}
