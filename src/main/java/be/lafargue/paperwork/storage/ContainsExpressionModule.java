package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import java.util.List;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;

/**
 * Reads and writes a {@link ContainsExpression} as a bare list of alternatives (e.g. {@code
 * [["swde"]]}), not as an object wrapping a single {@code alternatives} field: core stays free of
 * any serialization library, and the YAML/JSON shape matches the hand-written format it replaces.
 */
final class ContainsExpressionModule extends SimpleModule {

  ContainsExpressionModule() {
    addSerializer(ContainsExpression.class, new Serializer());
    addDeserializer(ContainsExpression.class, new Deserializer());
  }

  private static final class Serializer extends ValueSerializer<ContainsExpression> {
    @Override
    public void serialize(ContainsExpression value, JsonGenerator gen, SerializationContext ctxt) {
      ctxt.writeValue(gen, value.alternatives());
    }
  }

  private static final class Deserializer extends ValueDeserializer<ContainsExpression> {
    @Override
    public ContainsExpression deserialize(JsonParser p, DeserializationContext ctxt) {
      List<List<String>> alternatives = ctxt.readValue(p, new TypeReference<List<List<String>>>() {});
      return new ContainsExpression(alternatives);
    }
  }
}
