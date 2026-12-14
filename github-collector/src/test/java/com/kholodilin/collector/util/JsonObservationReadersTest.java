package com.kholodilin.collector.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.collector.model.IncompleteObservationException;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class JsonObservationReadersTest {
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void scalarsCoverRequiredOptionalAndInvalidValues() {
    JsonNode node =
        json.readTree(
            """
            {"name":" demo ","blank":"  ","count":3,"flag":true,"when":"2026-12-01T12:00:00Z","badWhen":"nope","incomplete_results":true}
            """);
    assertThat(JsonObservationScalars.requiredText(node, "name")).isEqualTo("demo");
    assertThat(JsonObservationScalars.optionalText(node, "missing")).isNull();
    assertThat(JsonObservationScalars.optionalText(node, "blank")).isNull();
    assertThat(JsonObservationScalars.optionalText(null, "name")).isNull();
    assertThat(JsonObservationScalars.requiredBoolean(node, "flag")).isTrue();
    assertThat(JsonObservationScalars.optionalBoolean(node, "missing", false)).isFalse();
    assertThat(JsonObservationScalars.optionalBoolean(node, "flag", false)).isTrue();
    assertThat(JsonObservationScalars.optionalInstant(node, "when"))
        .isEqualTo(Instant.parse("2026-12-01T12:00:00Z"));
    assertThat(JsonObservationScalars.optionalInstant(node, "missing")).isNull();
    assertThat(JsonObservationScalars.requiredNonNegativeLong(node, "count")).isEqualTo(3L);
    assertThat(JsonObservationScalars.requiredUtcDate(node, "when"))
        .isEqualTo(LocalDate.of(2026, 12, 1));
    assertThat(JsonObservationScalars.optionalIncompleteResults(node)).isTrue();
    assertThat(JsonObservationScalars.optionalIncompleteResults(json.readTree("{}"))).isFalse();

    assertThatThrownBy(() -> JsonObservationScalars.requiredText(null, "name"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationScalars.requiredText(node, "count"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationScalars.optionalText(node, "count"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationScalars.requiredBoolean(node, "name"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationScalars.optionalBoolean(node, "name", false))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationScalars.optionalInstant(node, "badWhen"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationScalars.requiredNonNegativeLong(node, "name"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(
            () -> JsonObservationScalars.requiredNonNegativeLong(json.readTree("{\"count\":-1}"), "count"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationScalars.requiredUtcDate(node, "badWhen"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(
            () ->
                JsonObservationScalars.optionalIncompleteResults(
                    json.readTree("{\"incomplete_results\":null}")))
        .isInstanceOf(IncompleteObservationException.class);
  }

  @Test
  void fieldsCoverStructuralGuardsAndGithubIds() {
    JsonNode object = json.readTree("{\"id\":42,\"textId\":\" 99 \",\"items\":[1],\"bad\":true}");
    JsonObservationFields.requirePositivePageSize(10);
    assertThat(JsonObservationFields.isAbsentJson(null)).isTrue();
    assertThat(JsonObservationFields.present(object)).isTrue();
    JsonObservationFields.requireObject(object);
    assertThat(JsonObservationFields.requireArrayNode(object.get("items")).isArray()).isTrue();
    assertThat(JsonObservationFields.requiredArray(object, "items")).isEqualTo(object.get("items"));
    assertThat(JsonObservationFields.requiredGithubId(object, "id")).isEqualTo("42");
    assertThat(JsonObservationFields.requiredGithubId(object, "textId")).isEqualTo("99");

    assertThatThrownBy(() -> JsonObservationFields.requirePositivePageSize(0))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationFields.requireObject(null))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationFields.requireArrayNode(object))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationFields.requiredArray(object, "missing"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationFields.requiredArray(object, "bad"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(() -> JsonObservationFields.requiredGithubId(object, "bad"))
        .isInstanceOf(IncompleteObservationException.class);
    assertThatThrownBy(
            () -> JsonObservationFields.requiredGithubId(json.readTree("{\"id\":\"  \"}"), "id"))
        .isInstanceOf(IncompleteObservationException.class);
  }
}
