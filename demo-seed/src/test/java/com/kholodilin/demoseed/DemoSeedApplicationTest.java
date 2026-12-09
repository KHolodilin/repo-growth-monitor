package com.kholodilin.demoseed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.Resource;

class DemoSeedApplicationTest {

  @Test
  void runLoadsAfterOptionalSchemaWait() throws Exception {
    DemoSeedService service = mock(DemoSeedService.class);
    when(service.count()).thenReturn(new DemoSeedService.SeedCounts(34, 71, 5));
    DemoSeedSettings settings =
        new DemoSeedSettings("ui", 1L, null, null, null, 30, LocalDate.of(2026, 3, 9), 12);

    assertThatCode(() -> DemoSeedApplication.run(settings, service)).doesNotThrowAnyException();

    verify(service).waitForProductSchema(any());
    verify(service).load(settings);
    verify(service).count();
  }

  @Test
  void runSkipsWaitWhenConfiguredZero() throws Exception {
    DemoSeedService service = mock(DemoSeedService.class);
    when(service.count()).thenReturn(new DemoSeedService.SeedCounts(1, 1, 1));
    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));

    DemoSeedApplication.run(settings, service);

    verify(service, Mockito.never()).waitForProductSchema(any());
    verify(service).load(settings);
  }

  @Test
  void demoSeedRunnerWiresFactoryAndRuns() throws Exception {
    DataSource dataSource = mock(DataSource.class);
    DemoSeedProperties properties = new DemoSeedProperties();
    properties.setSchemaWaitSeconds(0);
    DemoSeedService service = mock(DemoSeedService.class);
    when(service.count()).thenReturn(new DemoSeedService.SeedCounts(1, 1, 1));

    try (MockedStatic<DemoSeedFactory> factoryMock = Mockito.mockStatic(DemoSeedFactory.class);
        MockedStatic<DemoSeedApplication> appMock =
            Mockito.mockStatic(DemoSeedApplication.class, Mockito.CALLS_REAL_METHODS)) {
      factoryMock.when(() -> DemoSeedFactory.create(dataSource, properties)).thenReturn(service);
      appMock
          .when(
              () ->
                  DemoSeedApplication.run(any(DemoSeedSettings.class), any(DemoSeedService.class)))
          .thenAnswer(inv -> null);

      ApplicationRunner runner = new DemoSeedApplication().demoSeedRunner(dataSource, properties);
      runner.run(mock(ApplicationArguments.class));

      factoryMock.verify(() -> DemoSeedFactory.create(dataSource, properties));
      appMock.verify(
          () -> DemoSeedApplication.run(any(DemoSeedSettings.class), any(DemoSeedService.class)));
    }
  }

  @Test
  void bootstrapAndMainSucceedWhenSpringExitsZero() throws Exception {
    ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
    PrintStream originalOut = System.out;
    ByteArrayOutputStream captured = new ByteArrayOutputStream();
    try (MockedStatic<SpringApplication> springMock = Mockito.mockStatic(SpringApplication.class);
        PrintStream capture = new PrintStream(captured, true, StandardCharsets.UTF_8)) {
      System.setOut(capture);
      springMock
          .when(() -> SpringApplication.run(DemoSeedApplication.class, new String[0]))
          .thenReturn(context);
      springMock.when(() -> SpringApplication.exit(context)).thenReturn(0);
      assertThat(DemoSeedApplication.bootstrap(new String[0])).isZero();
      assertThatCode(() -> DemoSeedApplication.main(new String[0])).doesNotThrowAnyException();
    } finally {
      System.setOut(originalOut);
    }
    assertThat(captured.toString(StandardCharsets.UTF_8))
        .contains("KHOLODILIN LABS")
        .contains("Repo Growth Monitor");
  }

  @Test
  void mainFailsWhenSpringExitsNonZero() throws Exception {
    ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
    try (MockedStatic<SpringApplication> springMock = Mockito.mockStatic(SpringApplication.class)) {
      springMock
          .when(() -> SpringApplication.run(DemoSeedApplication.class, new String[0]))
          .thenReturn(context);
      springMock.when(() -> SpringApplication.exit(context)).thenReturn(2);
      assertThatThrownBy(() -> DemoSeedApplication.main(new String[0]))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("exit");
    }
  }

  @Test
  void printBannerSkipsMissingResource() throws Exception {
    Resource banner = mock(Resource.class);
    when(banner.exists()).thenReturn(false);
    assertThatCode(() -> DemoSeedApplication.printBanner(banner)).doesNotThrowAnyException();
  }

  @Test
  void printBannerWritesResourceBody() throws Exception {
    Resource banner = mock(Resource.class);
    when(banner.exists()).thenReturn(true);
    when(banner.getInputStream())
        .thenReturn(new ByteArrayInputStream("hello ${application.version}".getBytes(StandardCharsets.UTF_8)));
    PrintStream originalOut = System.out;
    ByteArrayOutputStream captured = new ByteArrayOutputStream();
    try (PrintStream capture = new PrintStream(captured, true, StandardCharsets.UTF_8)) {
      System.setOut(capture);
      DemoSeedApplication.printBanner(banner);
    } finally {
      System.setOut(originalOut);
    }
    assertThat(captured.toString(StandardCharsets.UTF_8)).contains("hello");
  }
}
