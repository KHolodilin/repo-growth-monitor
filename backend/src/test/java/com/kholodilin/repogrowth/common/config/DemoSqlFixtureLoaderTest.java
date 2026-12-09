package com.kholodilin.repogrowth.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.support.DemoSqlFixtureLoader;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class DemoSqlFixtureLoaderTest {

  @Test
  void splitStatementsHonorsDollarQuotesAndLineComments() {
    String script =
        """
        -- comment;
        SELECT 1;
        DO $$ BEGIN PERFORM 1; END $$;
        SELECT 'a;b';
        """;
    List<String> parts = DemoSqlFixtureLoader.splitStatements(script);
    assertThat(parts).hasSize(3);
    assertThat(parts.get(1)).contains("DO $$");
    assertThat(parts.get(2)).isEqualTo("SELECT 'a;b'");
  }

  @Test
  void paramsRejectInvalidHistory() {
    assertThatThrownBy(() ->
            new DemoSqlFixtureLoader.Params(
                "ui", 1L, null, null, null, 0, LocalDate.of(2026, 1, 1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void uiFactoryDefaults() {
    var params = DemoSqlFixtureLoader.Params.ui(LocalDate.of(2026, 3, 9));
    assertThat(params.preset()).isEqualTo("ui");
    assertThat(params.historyDays()).isEqualTo(30);
    assertThat(DemoSqlFixtureLoader.ORDERED_FILES).hasSize(7);
  }
}
