package com.kholodilin.repogrowth.badges.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PublicIdGeneratorTest {

  @Test
  void nextProducesTwentyFourLowercaseHexCharacters() {
    String id = PublicIdGenerator.next();
    assertThat(id).hasSize(24).matches("[0-9a-f]{24}");
  }

  @Test
  void successiveIdsDiffer() {
    Set<String> ids = new HashSet<>();
    for (int i = 0; i < 32; i++) {
      assertThat(ids.add(PublicIdGenerator.next())).isTrue();
    }
  }

  @Test
  void generatorKeepsSecureRandom() throws Exception {
    Field random = PublicIdGenerator.class.getDeclaredField("RANDOM");
    random.setAccessible(true);
    assertThat(random.get(null)).isInstanceOf(SecureRandom.class);
  }
}
