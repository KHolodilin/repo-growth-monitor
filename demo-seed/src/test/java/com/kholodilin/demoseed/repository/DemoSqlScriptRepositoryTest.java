package com.kholodilin.demoseed.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;

class DemoSqlScriptRepositoryTest {

  private final DemoSqlScriptRepository repository = new DemoSqlScriptRepository();

  @Test
  void splitStatementsKeepsDollarQuotedBlocks() {
    String script =
        """
        CREATE FUNCTION f() RETURNS void AS $$
        BEGIN
          PERFORM 1;
        END;
        $$ LANGUAGE plpgsql;
        SELECT 1;
        """;
    List<String> parts = repository.splitStatements(script);
    assertThat(parts).hasSize(2);
    assertThat(parts.get(0)).contains("$$").contains("PERFORM 1");
    assertThat(parts.get(1)).isEqualTo("SELECT 1");
  }

  @Test
  void splitStatementsSkipsLineAndBlockComments() {
    String script =
        """
        -- leading
        SELECT 1; /* mid */ SELECT 2;
        """;
    assertThat(repository.splitStatements(script)).containsExactly("SELECT 1", "SELECT 2");
  }

  @Test
  void splitStatementsHandlesEscapedQuotes() {
    assertThat(repository.splitStatements("SELECT 'it''s';")).containsExactly("SELECT 'it''s'");
  }

  @Test
  void splitStatementsRejectsUnclosedDollarQuote() {
    assertThatThrownBy(() -> repository.splitStatements("DO $$ BEGIN"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unclosed dollar quote");
  }

  @Test
  void splitStatementsRejectsUnclosedBlockComment() {
    assertThatThrownBy(() -> repository.splitStatements("SELECT 1; /* oops"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unclosed block comment");
  }

  @Test
  void orderedFilesAndClasspathScriptsExist() {
    assertThat(DemoSqlScriptRepository.ORDERED_FILES).hasSize(7);
    for (String file : DemoSqlScriptRepository.ORDERED_FILES) {
      assertThat(repository.readClasspath(DemoSqlScriptRepository.CLASSPATH_DIR + file))
          .isNotBlank();
    }
    assertThat(repository.readClasspath(DemoSqlScriptRepository.CLASSPATH_DIR + "seed.sql"))
        .contains("00-params.sql");
  }

  @Test
  void readClasspathMissingThrows() {
    assertThatThrownBy(() -> repository.readClasspath("fixtures/demo/no-such.sql"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Could not read");
  }

  @Test
  void executeScriptRunsStatementsAndWrapsFailures() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    repository.executeScript(connection, "SELECT 1;", "label.sql");
    verify(statement).execute("SELECT 1");

    doThrow(new SQLException("boom")).when(statement).execute(anyString());
    assertThatThrownBy(() -> repository.executeScript(connection, "SELECT 2;", "bad.sql"))
        .isInstanceOf(SQLException.class)
        .hasMessageContaining("Failed in bad.sql");
  }

  @Test
  void splitStatementsIgnoresBareDollarWithoutTag() {
    assertThat(repository.splitStatements("SELECT $1;")).containsExactly("SELECT $1");
  }

  @Test
  void splitStatementsKeepsTrailingWithoutSemicolon() {
    assertThat(repository.splitStatements("SELECT 1")).containsExactly("SELECT 1");
  }

  @Test
  void splitStatementsSkipsCommentToEofAndNamedDollarTags() {
    assertThat(repository.splitStatements("-- only comment")).isEmpty();
    assertThat(repository.splitStatements("DO $tag$ SELECT 1; $tag$; SELECT 2;"))
        .hasSize(2)
        .first()
        .asString()
        .contains("$tag$");
  }

  @Test
  void executeScriptSkipsBlankFragments() throws Exception {
    Connection connection = mock(Connection.class);
    Statement statement = mock(Statement.class);
    when(connection.createStatement()).thenReturn(statement);
    repository.executeScript(connection, "   ; SELECT 1;", "blank.sql");
    verify(statement).execute("SELECT 1");
  }
}
