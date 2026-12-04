package com.kholodilin.repogrowth.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kholodilin.repogrowth.common.model.period.Period;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

class PeriodJacksonModuleTest {

  @Test
  void serializesAndDeserializesWireValues() throws Exception {
    SimpleModule module = new SimpleModule();
    module.addSerializer(Period.class, new PeriodJacksonModule.Serializer());
    module.addDeserializer(Period.class, new PeriodJacksonModule.Deserializer());
    JsonMapper mapper = JsonMapper.builder().addModule(module).build();

    assertThat(mapper.writeValueAsString(Period.D7)).isEqualTo("\"7d\"");
    assertThat(mapper.readValue("\"30d\"", Period.class)).isEqualTo(Period.D30);
    assertThatThrownBy(() -> mapper.readValue("\"nope\"", Period.class))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unsupported period");
  }
}
