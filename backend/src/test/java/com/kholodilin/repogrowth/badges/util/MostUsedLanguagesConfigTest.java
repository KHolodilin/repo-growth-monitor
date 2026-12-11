package com.kholodilin.repogrowth.badges.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.badges.model.BadgeType;
import com.kholodilin.repogrowth.badges.model.config.MostUsedLanguagesConfig;
import com.kholodilin.repogrowth.common.api.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MostUsedLanguagesConfigTest {
  private final BadgeConfigCodec codec = new BadgeConfigCodec(JsonMapper.builder().build());
  private final BadgeConfigFactory factory = new BadgeConfigFactory();

  @Test
  void defaultsAreTopThreeWithOwner() {
    MostUsedLanguagesConfig defaults = MostUsedLanguagesConfig.defaults();
    assertThat(defaults.count()).isEqualTo(3);
    assertThat(defaults.showOwner()).isTrue();
    assertThat(defaults.type()).isEqualTo(BadgeType.MOST_USED_LANGUAGES);
  }

  @Test
  void codecRoundTripsCountAndShowOwner() {
    MostUsedLanguagesConfig config = new MostUsedLanguagesConfig(10, false);
    String json = codec.write(config, "Languages");
    assertThat(json)
        .contains("\"type\":\"MOST_USED_LANGUAGES\"")
        .contains("\"count\":10")
        .contains("\"showOwner\":false");
    assertThat(codec.read(BadgeType.MOST_USED_LANGUAGES, json)).isEqualTo(config);
    assertThat(codec.readName(json)).isEqualTo("Languages");
  }

  @Test
  void codecFallsBackToDefaultsForBlankAndMissingFields() {
    assertThat(codec.read(BadgeType.MOST_USED_LANGUAGES, null))
        .isEqualTo(MostUsedLanguagesConfig.defaults());
    assertThat(codec.read(BadgeType.MOST_USED_LANGUAGES, "{}"))
        .isEqualTo(MostUsedLanguagesConfig.defaults());
    assertThat(codec.read(BadgeType.MOST_USED_LANGUAGES, "{\"count\":5}"))
        .isEqualTo(new MostUsedLanguagesConfig(5, true));
  }

  @Test
  void factoryMapsTopCountAndShowOwnerWithoutTopDefaults() {
    assertThat(create(null, null)).isEqualTo(MostUsedLanguagesConfig.defaults());
    assertThat(create(5, false)).isEqualTo(new MostUsedLanguagesConfig(5, false));
    assertThat(create(10, true)).isEqualTo(new MostUsedLanguagesConfig(10, true));
  }

  @Test
  void factoryKeepsInvalidCountSoValidationCanRejectIt() {
    assertThat(((MostUsedLanguagesConfig) create(4, true)).count()).isEqualTo(4);
  }

  @Test
  void validatorAcceptsOnlyThreeFiveTen() {
    for (int ok : List.of(3, 5, 10)) {
      BadgeMostUsedLanguagesConfigValidator.validate(new MostUsedLanguagesConfig(ok, true), null);
    }
    for (int bad : List.of(-1, 0, 1, 2, 4, 6, 7, 11, 100)) {
      assertThatThrownBy(() ->
              BadgeMostUsedLanguagesConfigValidator.validate(
                  new MostUsedLanguagesConfig(bad, true), null))
          .isInstanceOf(ApiException.class)
          .hasMessageContaining("3, 5, or 10");
    }
  }

  @Test
  void validatorRejectsRepositoryBinding() {
    assertThatThrownBy(() ->
            BadgeMostUsedLanguagesConfigValidator.validate(MostUsedLanguagesConfig.defaults(), 7L))
        .isInstanceOf(ApiException.class)
        .hasMessageContaining("must not bind a repository");
  }

  private Object create(Integer topCount, Boolean showOwner) {
    return factory.create(
        BadgeType.MOST_USED_LANGUAGES,
        null,
        null,
        null,
        null,
        null,
        showOwner,
        null,
        topCount,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }
}
