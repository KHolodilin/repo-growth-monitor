package com.kholodilin.collector.integration.github;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GraphQLPathlessErrorTest {
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void messageRequiresObjectRootWithoutDataPayload() {
    assertThat(GraphQLPathlessError.message(null)).isNull();
    assertThat(GraphQLPathlessError.message(json.readTree("[]"))).isNull();
    assertThat(GraphQLPathlessError.message(json.readTree("{\"data\":{\"a\":1}}"))).isNull();
    assertThat(GraphQLPathlessError.message(json.readTree("{\"data\":{}}"))).isNull();
  }

  @Test
  void firstPathlessErrorMessageIsReturned() {
    assertThat(
            GraphQLPathlessError.message(
                json.readTree(
                    "{\"errors\":[{\"message\":\"rate\",\"path\":[\"a\"]},{\"message\":\"ban\"}]}")))
        .isEqualTo("ban");
    assertThat(
            GraphQLPathlessError.message(
                json.readTree("{\"errors\":[{\"message\":\"x\",\"path\":[]}]}")))
        .isEqualTo("x");
    assertThat(GraphQLPathlessError.message(json.readTree("{\"errors\":[{}]}")))
        .isEqualTo("graphql_error");
  }

  @Test
  void nonArrayErrorsAndEmptyMessagesAreIgnored() {
    assertThat(GraphQLPathlessError.message(json.readTree("{\"errors\":\"x\"}"))).isNull();
    assertThat(GraphQLPathlessError.message(json.readTree("{}"))).isNull();
    assertThat(
            GraphQLPathlessError.message(json.readTree("{\"errors\":[null,{\"path\":[\"a\"]}]}")))
        .isNull();
    assertThat(GraphQLPathlessError.message(json.readTree("{\"errors\":[{\"message\":null}]}")))
        .isEqualTo("graphql_error");
  }
}
