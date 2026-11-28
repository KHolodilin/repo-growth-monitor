package com.kholodilin.repogrowth.collection.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kholodilin.repogrowth.collection.repository.CollectionRequestStatusJdbcRepository;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CollectionRequestStatusServiceTest {

  @Test
  void statusLoadsRequestAndTasksOrThrows() {
    CollectionRequestStatusJdbcRepository repo = mock(CollectionRequestStatusJdbcRepository.class);
    CollectionRequestStatusService service = new CollectionRequestStatusService(repo);
    UUID id = UUID.fromString("11111111-1111-1111-1111-111111111111");

    when(repo.findRequest(id)).thenReturn(List.of());
    assertThatThrownBy(() -> service.status(id))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("Collection request not found");

    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", id);
    row.put("state", "RUNNING");
    when(repo.findRequest(id)).thenReturn(List.of(row));
    when(repo.findTasks(id)).thenReturn(List.of(Map.of("task", "TRAFFIC")));

    Map<String, Object> response = service.status(id);
    assertThat(response.get("state")).isEqualTo("RUNNING");
    assertThat(response.get("tasks")).isEqualTo(List.of(Map.of("task", "TRAFFIC")));
  }
}
