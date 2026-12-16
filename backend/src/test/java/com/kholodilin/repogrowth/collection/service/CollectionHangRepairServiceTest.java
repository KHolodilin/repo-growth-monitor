package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.repository.CollectionHangRepairJdbcRepository;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CollectionHangRepairServiceTest {
  CollectionHangRepairJdbcRepository repository;
  CollectionHangRepairService service;

  @BeforeEach
  void setUp() {
    repository = mock(CollectionHangRepairJdbcRepository.class);
    service = new CollectionHangRepairService(repository);
  }

  @Test
  void dryRunReportsCandidatesWithoutMutating() {
    UUID id = UUID.randomUUID();
    when(repository.findExpiredActive(eq(List.of(id)), any(), eq(10)))
        .thenReturn(List.of(Map.of("requestId", 9L, "requestPublicId", id)));

    Map<String, Object> report = service.dryRun(List.of(id), Duration.ofMinutes(25), 10);

    assertThat(report.get("dryRun")).isEqualTo(true);
    assertThat(report.get("count")).isEqualTo(1);
    verify(repository, never()).cancelExpiredActive(anyLong(), any());
  }

  @Test
  void applyCancelsEachExpiredActiveCandidate() {
    when(repository.findExpiredActive(isNull(), any(), eq(50)))
        .thenReturn(List.of(Map.of("requestId", 3L), Map.of("requestId", 4L)));
    when(repository.cancelExpiredActive(eq(3L), any())).thenReturn(1);
    when(repository.cancelExpiredActive(eq(4L), any())).thenReturn(1);

    Map<String, Object> report = service.apply(null, Duration.ofMinutes(25), 50);

    assertThat(report.get("dryRun")).isEqualTo(false);
    assertThat(report.get("repaired")).isEqualTo(2);
    verify(repository).cancelExpiredActive(eq(3L), any());
    verify(repository).cancelExpiredActive(eq(4L), any());
  }
}
