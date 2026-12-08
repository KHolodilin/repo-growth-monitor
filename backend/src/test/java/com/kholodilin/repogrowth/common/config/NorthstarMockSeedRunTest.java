package com.kholodilin.repogrowth.common.config;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.kholodilin.repogrowth.common.service.NorthstarSeedService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class NorthstarMockSeedRunTest {

  @Test
  void runDelegatesToSeedServiceOnce() {
    NorthstarSeedService seedService = mock(NorthstarSeedService.class);
    Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
    NorthstarMockSeed runner = new NorthstarMockSeed(seedService, clock);

    runner.run(new DefaultApplicationArguments(new String[0]));

    verify(seedService).seedFullFixture();
    verifyNoMoreInteractions(seedService);
  }
}
