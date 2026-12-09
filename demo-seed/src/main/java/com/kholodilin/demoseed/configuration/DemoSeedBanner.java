package com.kholodilin.demoseed.configuration;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** Prints the shared KHOLODILIN LABS banner (same asset style as backend/collector). */
public final class DemoSeedBanner {

  static final String RESOURCE = "banner.txt";

  private DemoSeedBanner() {}

  public static void print(PrintStream out) {
    String text = readBanner().replace("${application.version}", applicationVersion());
    out.println(text);
  }

  static String readBanner() {
    ClassLoader loader = Thread.currentThread().getContextClassLoader();
    if (loader == null) {
      loader = DemoSeedBanner.class.getClassLoader();
    }
    try (InputStream in = loader.getResourceAsStream(RESOURCE)) {
      if (in == null) {
        throw new IllegalStateException("Missing classpath resource " + RESOURCE);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException ex) {
      throw new IllegalStateException("Could not read " + RESOURCE, ex);
    }
  }

  static String applicationVersion() {
    Package pkg = DemoSeedBanner.class.getPackage();
    if (pkg != null) {
      String version = pkg.getImplementationVersion();
      if (version != null && !version.isBlank()) {
        return version;
      }
    }
    return "dev";
  }
}
