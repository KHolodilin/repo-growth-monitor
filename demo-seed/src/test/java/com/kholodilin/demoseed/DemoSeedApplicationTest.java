package com.kholodilin.demoseed;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.demoseed.configuration.DemoSeedBanner;
import com.kholodilin.demoseed.configuration.DemoSeedSettings;
import com.kholodilin.demoseed.service.DemoSeedService;
import java.sql.Connection;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class DemoSeedApplicationTest {

  @Test
  void runLoadsAfterOptionalSchemaWait() throws Exception {
    DemoSeedService service = mock(DemoSeedService.class);
    Connection connection = mock(Connection.class);
    when(service.count(connection)).thenReturn(new DemoSeedService.SeedCounts(34, 71, 5));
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

    try (MockedStatic<DemoSeedApplication> mocked =
        Mockito.mockStatic(DemoSeedApplication.class, Mockito.CALLS_REAL_METHODS)) {
      mocked.when(() -> DemoSeedApplication.openConnection(settings)).thenReturn(connection);
      assertThatCode(() -> DemoSeedApplication.run(settings, service)).doesNotThrowAnyException();
    }

    verify(service).waitForProductSchema(any(), any());
    verify(service).load(connection, settings);
    verify(service).count(connection);
  }

  @Test
  void runSkipsWaitWhenConfiguredZero() throws Exception {
    DemoSeedService service = mock(DemoSeedService.class);
    Connection connection = mock(Connection.class);
    when(service.count(connection)).thenReturn(new DemoSeedService.SeedCounts(1, 1, 1));
    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));

    try (MockedStatic<DemoSeedApplication> mocked =
        Mockito.mockStatic(DemoSeedApplication.class, Mockito.CALLS_REAL_METHODS)) {
      mocked.when(() -> DemoSeedApplication.openConnection(settings)).thenReturn(connection);
      DemoSeedApplication.run(settings, service);
    }

    verify(service, Mockito.never()).waitForProductSchema(any(), any());
    verify(service).load(connection, settings);
  }

  @Test
  void mainPrintsBannerThenWiresEnvironmentSettingsIntoRun() throws Exception {
    DemoSeedSettings settings = DemoSeedSettings.ui(LocalDate.of(2026, 3, 9));
    try (MockedStatic<DemoSeedSettings> settingsMock = Mockito.mockStatic(DemoSeedSettings.class);
        MockedStatic<DemoSeedBanner> bannerMock = Mockito.mockStatic(DemoSeedBanner.class);
        MockedStatic<DemoSeedApplication> appMock =
            Mockito.mockStatic(DemoSeedApplication.class, Mockito.CALLS_REAL_METHODS)) {
      settingsMock.when(DemoSeedSettings::fromEnvironment).thenReturn(settings);
      appMock.when(() -> DemoSeedApplication.run(any(), any())).thenAnswer(inv -> null);
      DemoSeedApplication.main(new String[0]);
      bannerMock.verify(() -> DemoSeedBanner.print(System.out));
      appMock.verify(() -> DemoSeedApplication.run(eq(settings), any(DemoSeedService.class)));
    }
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
