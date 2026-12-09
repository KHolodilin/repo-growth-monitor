package com.kholodilin.demoseed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.repository.DemoSeedJdbcRepository;
import com.kholodilin.demoseed.repository.DemoSqlScriptRepository;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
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
  void beansWireScriptJdbcAndService() {
    DemoSeedProperties properties = new DemoSeedProperties();
    DataSource dataSource = mock(DataSource.class);
    DemoSeedApplication app = new DemoSeedApplication();

    DemoSqlScriptRepository scripts = app.demoSqlScriptRepository(properties);
    DemoSeedJdbcRepository jdbc = app.demoSeedJdbcRepository(dataSource, scripts);
    DemoSeedService service = app.demoSeedService(scripts, jdbc);

    assertThat(scripts.fixturesDir()).isEqualTo("fixtures/demo/");
    assertThat(jdbc).isNotNull();
    assertThat(service).isNotNull();
  }

  @Test
  void demoSeedRunnerDelegatesToServiceRun() throws Exception {
    DemoSeedProperties properties = new DemoSeedProperties();
    properties.setSchemaWaitSeconds(0);
    DemoSeedService service = mock(DemoSeedService.class);

    ApplicationRunner runner = new DemoSeedApplication().demoSeedRunner(service, properties);
    runner.run(mock(ApplicationArguments.class));

    verify(service).run(properties.toSettings());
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
        .thenReturn(
            new ByteArrayInputStream(
                "hello ${application.version}".getBytes(StandardCharsets.UTF_8)));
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
