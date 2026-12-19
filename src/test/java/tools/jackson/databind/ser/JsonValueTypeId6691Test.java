package tools.jackson.databind.ser;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.*;

import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonToken;
import tools.jackson.core.type.WritableTypeId;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.jsontype.TypeSerializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;
import tools.jackson.databind.testutil.DatabindTestUtil;
import tools.jackson.databind.util.StdConverter;

import static org.junit.jupiter.api.Assertions.assertEquals;

// [databind#6691]
class JsonValueTypeId6691Test extends DatabindTestUtil
{
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind")
    @JsonSubTypes(@JsonSubTypes.Type(Opt.class))
    interface Base { }

    @JsonTypeName("opt")
    record Opt(@JsonValue Optional<String> value) implements Base {
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        Opt { }
    }

    @JsonTypeName("ref")
    record Ref(@JsonValue AtomicReference<Object> value) implements Base { }

    @JsonTypeName("conv")
    record Converted(@JsonValue Name value) implements Base { }

    @JsonSerialize(converter = NameConverter.class)
    record Name(Object value) { }

    static class NameConverter extends StdConverter<Name, Object> {
        @Override
        public Object convert(Name name) { return name.value(); }
    }

    @JsonTypeName("bool")
    record Flag(@JsonValue @JsonFormat(shape = JsonFormat.Shape.NUMBER) Boolean value)
        implements Base { }

    record External(@JsonTypeInfo(use = JsonTypeInfo.Id.NAME,
            include = JsonTypeInfo.As.EXTERNAL_PROPERTY, property = "kind") Base p) { }

    record Wrapped(@JsonTypeInfo(use = JsonTypeInfo.Id.NAME,
            include = JsonTypeInfo.As.WRAPPER_OBJECT) Base p) { }

    private final ObjectMapper MAPPER = newJsonMapper();

    @Test
    void optionalScalarRoundTrip() throws Exception {
        Opt input = new Opt(Optional.of("x"));
        String json = MAPPER.writeValueAsString(input);
        assertEquals("""
                ["opt","x"]""", json);
        assertEquals(input, MAPPER.readValue(json, Base.class));
    }

    @Test
    void optionalWithCustomStringSerializer() throws Exception {
        StdSerializer<String> serializer = new StdSerializer<>(String.class) {
            @Override
            public void serialize(String value, JsonGenerator gen, SerializationContext ctxt) {
                gen.writeStartObject();
                gen.writeStringProperty("value", value);
                gen.writeEndObject();
            }

            @Override
            public void serializeWithType(String value, JsonGenerator gen,
                    SerializationContext ctxt, TypeSerializer typeSer) {
                WritableTypeId id = typeSer.writeTypePrefix(gen, ctxt,
                        typeSer.typeId(value, JsonToken.START_OBJECT));
                gen.writeStringProperty("value", value);
                typeSer.writeTypeSuffix(gen, ctxt, id);
            }
        };
        ObjectMapper mapper = jsonMapperBuilder()
                .addModule(new SimpleModule().addSerializer(serializer))
                .build();
        assertEquals("""
                {"kind":"opt","value":"x"}""",
                mapper.writeValueAsString(new Opt(Optional.of("x"))));
    }

    @Test
    void referencedScalarAndObject() throws Exception {
        Ref input = new Ref(new AtomicReference<>(42));
        assertEquals("""
                ["ref",42]""", MAPPER.writeValueAsString(input));
        input.value().set(Map.of("n", 1));
        assertEquals("""
                {"kind":"ref","n":1}""", MAPPER.writeValueAsString(input));
    }

    @Test
    void convertedScalarAndObject() throws Exception {
        assertEquals("""
                ["conv","x"]""", MAPPER.writeValueAsString(new Converted(new Name("x"))));
        assertEquals("""
                {"kind":"conv","n":1}""",
                MAPPER.writeValueAsString(new Converted(new Name(Map.of("n", 1)))));
    }

    @Test
    void convertedNull() throws Exception {
        assertEquals("""
                ["conv",null]""", MAPPER.writeValueAsString(new Converted(new Name(null))));
    }

    @Test
    void externalTypeIdForReference() throws Exception {
        Ref input = new Ref(new AtomicReference<>("x"));
        assertEquals("""
                {"p":"x","kind":"ref"}""", MAPPER.writeValueAsString(new External(input)));
    }

    @Test
    void emptyReference() throws Exception {
        assertEquals("""
                {"p":null,"kind":"ref"}""",
                MAPPER.writeValueAsString(new External(new Ref(new AtomicReference<>()))));
        assertEquals("""
                {"p":{"opt":null}}""",
                MAPPER.writeValueAsString(new Wrapped(new Opt(Optional.empty()))));
    }

    @Test
    void numericBoolean() throws Exception {
        assertEquals("""
                ["bool",1]""", MAPPER.writeValueAsString(new Flag(true)));
    }
}
