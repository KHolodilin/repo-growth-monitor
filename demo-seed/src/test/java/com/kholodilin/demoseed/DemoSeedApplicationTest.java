package com.kholodilin.demoseed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedProperties;
import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class DemoSeedApplicationTest {

  @Test
  void runLoadsAfterOptionalSchemaWait() throws Exception {
    DemoSeedService service = mock(DemoSeedService.class);
    when(service.count()).thenReturn(new DemoSeedService.SeedCounts(34, 71, 5));
    DemoSeedSettings settings =
        new DemoSeedSettings(
            "jdbc:postgresql://localhost/x",
            "u",
            "p",
            "ui",
            1L,
            null,
            null,
            null,
            30,
            LocalDate.of(2026, 3, 9),
            12);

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
  void runOpensConnectionAndWiresFactory() throws Exception {
    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));
    DemoSeedProperties properties = new DemoSeedProperties();
    Connection connection = mock(Connection.class);
    DemoSeedService service = mock(DemoSeedService.class);
    when(service.count()).thenReturn(new DemoSeedService.SeedCounts(1, 1, 1));

    try (MockedStatic<DemoSeedApplication> appMock =
            Mockito.mockStatic(DemoSeedApplication.class, Mockito.CALLS_REAL_METHODS);
        MockedStatic<DemoSeedFactory> factoryMock = Mockito.mockStatic(DemoSeedFactory.class)) {
      appMock.when(() -> DemoSeedApplication.openConnection(settings)).thenReturn(connection);
      factoryMock.when(() -> DemoSeedFactory.create(connection, properties)).thenReturn(service);
      DemoSeedApplication.run(settings, properties);
      factoryMock.verify(() -> DemoSeedFactory.create(connection, properties));
      verify(service).load(settings);
    }
  }

  @Test
  void loadPropertiesBindsApplicationYaml() {
    DemoSeedProperties properties = DemoSeedApplication.loadProperties(new String[0]);
    assertThat(properties.normalizedFixturesDir()).isEqualTo("fixtures/demo/");
  }

  @Test
  void mainPrintsSharedBannerThenWiresEnvironmentSettingsIntoRun() throws Exception {
    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));
    DemoSeedProperties properties = new DemoSeedProperties();
    PrintStream originalOut = System.out;
    ByteArrayOutputStream captured = new ByteArrayOutputStream();
    try (MockedStatic<DemoSeedSettings> settingsMock = Mockito.mockStatic(DemoSeedSettings.class);
        MockedStatic<DemoSeedApplication> appMock =
            Mockito.mockStatic(DemoSeedApplication.class, Mockito.CALLS_REAL_METHODS);
        PrintStream capture = new PrintStream(captured, true, StandardCharsets.UTF_8)) {
      System.setOut(capture);
      settingsMock.when(DemoSeedSettings::fromEnvironment).thenReturn(settings);
      appMock.when(() -> DemoSeedApplication.loadProperties(any())).thenReturn(properties);
      appMock
          .when(() -> DemoSeedApplication.run(any(DemoSeedSettings.class), any(DemoSeedProperties.class)))
          .thenAnswer(inv -> null);
      DemoSeedApplication.main(new String[0]);
      appMock.verify(() -> DemoSeedApplication.run(eq(settings), eq(properties)));
    } finally {
      System.setOut(originalOut);
    }
    assertThat(captured.toString(StandardCharsets.UTF_8))
        .contains("KHOLODILIN LABS")
        .contains("Repo Growth Monitor");
  }

  @Test
  void openConnectionUsesDriverManager() {
    DemoSeedSettings settings =
        new DemoSeedSettings(
            "jdbc:postgresql://127.0.0.1:1/nope",
            "u",
            "p",
            "ui",
            1L,
            null,
            null,
            null,
            30,
            LocalDate.of(2026, 3, 9),
            0);
    assertThatCode(() -> DemoSeedApplication.openConnection(settings))
        .isInstanceOf(Exception.class);
  }
}
