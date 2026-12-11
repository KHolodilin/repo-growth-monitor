package com.kholodilin.repogrowth.stats.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.stats.model.RepositoryLanguageBytes;
import com.kholodilin.repogrowth.stats.model.RepositoryLanguageSnapshot;
import com.kholodilin.repogrowth.stats.repository.LanguageSnapshotRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LanguageSnapshotReadServiceTest {
  private static final Instant AT = Instant.parse("2026-06-01T12:00:00Z");

  @Mock LanguageSnapshotRepository snapshots;
  @InjectMocks LanguageSnapshotReadService service;

  @Test
  void batchReadDelegatesToRepository() {
    var snapshot =
        new RepositoryLanguageSnapshot(
            1L, 42L, "obs", AT, false, AT, List.of(new RepositoryLanguageBytes("Java", 10L)));
    when(snapshots.findLatestSuccessByRepositoryIds(List.of(42L)))
        .thenReturn(Map.of(42L, snapshot));

    assertThat(service.latestSuccessByRepositoryIds(List.of(42L))).containsEntry(42L, snapshot);
    verify(snapshots).findLatestSuccessByRepositoryIds(List.of(42L));
  }
}
