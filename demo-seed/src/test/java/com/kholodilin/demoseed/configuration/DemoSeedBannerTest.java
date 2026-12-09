package com.kholodilin.demoseed.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class DemoSeedBannerTest {

  @Test
  void readBannerMatchesSharedKhLabStyle() {
    String banner = DemoSeedBanner.readBanner();
    assertThat(banner).contains("KHOLODILIN LABS");
    assertThat(banner).contains("Repo Growth Monitor");
    assertThat(banner).contains("GitHub Analytics · Portfolio · Search · Topics · Collector");
    assertThat(banner).contains("${application.version}");
    assertThat(banner).contains("██");
  }

  @Test
  void printSubstitutesVersionPlaceholder() {
    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    DemoSeedBanner.print(new PrintStream(buffer, true, StandardCharsets.UTF_8));
    String printed = buffer.toString(StandardCharsets.UTF_8);
    assertThat(printed).contains("KHOLODILIN LABS");
    assertThat(printed).doesNotContain("${application.version}");
    assertThat(printed).contains(DemoSeedBanner.applicationVersion());
  }

  @Test
  void applicationVersionFallsBackToDevOutsidePackagedJar() {
    assertThat(DemoSeedBanner.applicationVersion()).isNotBlank();
  }
}
