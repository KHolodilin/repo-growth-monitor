package com.kholodilin.repogrowth.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kholodilin.repogrowth.collection.model.CollectionRequestCommandBinding;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

@SuppressWarnings("unchecked")
class CollectionRequestCommandJdbcRepositoryTest {

  private static final UUID PUBLIC = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

  JdbcTemplate jdbc;
  CollectionRequestCommandJdbcRepository repo;

  @BeforeEach
  void setUp() {
    jdbc = mock(JdbcTemplate.class);
    repo = new CollectionRequestCommandJdbcRepository(jdbc);
  }

  @Test
  void findBindingMapsTypedRow() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getLong("repository_id")).thenReturn(42L);
    when(rs.getLong("request_id")).thenReturn(9L);
    when(rs.getObject("public_id", UUID.class)).thenReturn(PUBLIC);
    when(rs.getBoolean("coalesced")).thenReturn(true);
    when(jdbc.query(contains("collection_request_command"), any(RowMapper.class), eq("scoped-key")))
        .thenAnswer(inv ->
            List.of(
                ((RowMapper<CollectionRequestCommandBinding>) inv.getArgument(1)).mapRow(rs, 0)));

    assertThat(repo.findBinding("scoped-key"))
        .containsExactly(new CollectionRequestCommandBinding(42L, 9L, PUBLIC, true));
  }
}
