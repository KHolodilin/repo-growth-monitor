package com.kholodilin.repogrowth.common.api;

import com.kholodilin.repogrowth.common.model.period.Period;
import org.springframework.boot.jackson.JacksonComponent;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;

/** Serializes {@link Period} as its wire value ({@code 7d}, {@code all}, …). */
@JacksonComponent
public final class PeriodJacksonModule {

  private PeriodJacksonModule() {}

  public static class Serializer extends ValueSerializer<Period> {
    @Override
    public void serialize(Period value, JsonGenerator gen, SerializationContext ctxt)
        throws JacksonException {
      gen.writeString(value.wire());
    }
  }

  public static class Deserializer extends ValueDeserializer<Period> {
    @Override
    public Period deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
      String raw = p.getValueAsString();
      return Period.tryParse(raw)
          .orElseThrow(() -> new IllegalArgumentException("Unsupported period: " + raw));
    }
  }
}
