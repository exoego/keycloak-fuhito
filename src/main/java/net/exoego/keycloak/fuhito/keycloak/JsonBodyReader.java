package net.exoego.keycloak.fuhito.keycloak;

import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonStreamContext;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.core.exc.InputCoercionException;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.deser.BeanDeserializerModifier;
import com.fasterxml.jackson.databind.deser.std.DelegatingDeserializer;
import com.fasterxml.jackson.databind.deser.std.StdScalarDeserializer;
import com.fasterxml.jackson.databind.exc.InvalidDefinitionException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.fasterxml.jackson.databind.util.ClassUtil;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.Provider;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.JsonNumbers;
import net.exoego.keycloak.fuhito.domain.Unchecked;
import org.keycloak.services.ErrorResponseException;
import org.keycloak.services.util.ObjectMapperResolver;
import org.keycloak.utils.KeycloakSessionUtil;

/**
 * Reads the JSON body of a request to the extension as Keycloak reads a body, but a key that one object gives twice
 * fails with 400 and {@code invalid.duplicate_key}. Keycloak would keep the last value. A key that the body does not
 * have fails with 400 and {@code invalid.unknown_key}. Keycloak would name a Java type and a line in place of the
 * path of the key. A value of another JSON type than its field, such as {@code "3"} or {@code 3.7} for a whole
 * number, or {@code null} for a field that is never null, fails with 400 and {@code invalid.type}. Keycloak would
 * turn it into the type of the field. A whole number outside the range of its field, such as {@code 2147483648} for
 * an int, fails with 400 and {@code invalid.out_of_range}, and a number longer than Jackson reads fails with 400 and
 * {@code invalid.too_long}. A decimal number with an exponent that Jackson cannot read, such as
 * {@code 1e9999999999}, fails with 400 and {@code invalid.number}. Keycloak would answer these with an error that
 * names no field. A decimal number is read as it is written, also in a row of an import. Keycloak would read it as a
 * double, which can give another number, such as {@code 50} for {@code 50.000000000000001}. A date is a text that
 * {@link Checks#optionalDate(String, String)} takes. An empty text or one of only spaces fails with 400 and
 * {@code invalid.blank}, as such a text of another field does, and another text fails with 400 and
 * {@code invalid.date}. Keycloak would also take a date and time, a year with a sign, an array of numbers, and an
 * empty text. An {@link ExtensionId} is a text that {@link ExtensionId#hasForm(String)} takes. An empty text or one
 * of only spaces fails with 400 and {@code invalid.blank}, and another text fails with 400 and {@code invalid.id}.
 * Every body of the
 * extension is a record of the extension, and only such a record is read here. So the endpoints of Keycloak read
 * their bodies as before.
 */
@Provider
@Consumes(MediaType.APPLICATION_JSON)
public class JsonBodyReader implements MessageBodyReader<Record> {

    private static final String DUPLICATE_KEY = "invalid.duplicate_key";
    private static final String UNKNOWN_KEY = "invalid.unknown_key";
    private static final String TYPE = "invalid.type";
    private static final String OUT_OF_RANGE = "invalid.out_of_range";
    private static final String TOO_LONG = "invalid.too_long";
    private static final String NUMBER = "invalid.number";
    private static final String DATE = "invalid.date";
    private static final String BLANK = "invalid.blank";
    private static final String ID = "invalid.id";
    private static final String EXTENSION = "net.exoego.keycloak.fuhito.";

    static final ObjectReader READER = strictReader(new ObjectMapperResolver().getContext(Record.class))
            .with(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .without(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);

    // The whole numbers of the bodies are int and long, and their columns have the same range.
    private static final Map<Class<?>, List<String>> LIMITS = Map.of(
            Integer.TYPE, List.of(Integer.toString(Integer.MIN_VALUE), Integer.toString(Integer.MAX_VALUE)),
            Long.TYPE, List.of(Long.toString(Long.MIN_VALUE), Long.toString(Long.MAX_VALUE)));

    /**
     * Creates the reader.
     */
    public JsonBodyReader() {
    }

    @Override
    public boolean isReadable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
        return type.getName().startsWith(EXTENSION);
    }

    @Override
    public Record readFrom(Class<Record> type, Type genericType, Annotation[] annotations, MediaType mediaType,
            MultivaluedMap<String, String> httpHeaders, InputStream entityStream) throws IOException {
        ObjectReader reader = READER.forType(genericType);
        try (JsonParser parser = reader.createParser(entityStream)) {
            try {
                return parser.nextToken() == null ? null : reader.readValue(parser);
            } catch (JsonProcessingException e) {
                // Jackson wraps the error of a body that is too large.
                if (e.getCause() instanceof ErrorResponseException refused) {
                    throw refused;
                }
                Optional<ErrorResponseException> answer = answerOf(parser, e);
                if (answer.isPresent()) {
                    throw answer.get();
                }
                // As Keycloak reads a body, so that its error handlers answer as before.
                if (e instanceof MismatchedInputException || e instanceof InvalidDefinitionException) {
                    throw e;
                }
                throw new WebApplicationException(e, Response.Status.BAD_REQUEST);
            }
        }
    }

    // The answer of the extension to each error of Jackson that it tells apart, in this order.
    private static Optional<ErrorResponseException> answerOf(JsonParser parser, JsonProcessingException e) {
        return duplicateKey(parser, e).map(key -> badRequest(DUPLICATE_KEY, Map.of("field", key)))
                .or(() -> e instanceof UnrecognizedPropertyException unknown
                        ? Optional.of(badRequest(UNKNOWN_KEY, Map.of("field", pathOf(unknown.getPath()))))
                        : Optional.empty())
                .or(() -> blankText(e).map(params -> badRequest(BLANK, params)))
                .or(() -> badDate(e).map(params -> badRequest(DATE, params)))
                .or(() -> badId(e).map(params -> badRequest(ID, params)))
                .or(() -> wrongType(e).map(params -> badRequest(TYPE, params)))
                .or(() -> outOfRange(e).map(params -> badRequest(OUT_OF_RANGE, params)))
                .or(() -> longNumber(parser, e).map(field -> badRequest(TOO_LONG, Map.of("field", field,
                        "max", Integer.toString(parser.streamReadConstraints().getMaxNumberLength())))))
                .or(() -> unreadableNumber(parser, e).map(field -> badRequest(NUMBER, Map.of("field", field,
                        "value", Unchecked.runIo(parser::getText)))));
    }

    private static ErrorResponseException badRequest(String code, Map<String, String> params) {
        return new ErrorResponseException(KeycloakRequestContext.errorResponse(Response.Status.BAD_REQUEST, code,
                params, KeycloakRequestContext.localeOf(KeycloakSessionUtil.getKeycloakSession())));
    }

    // A copy, so that the mapper of Keycloak keeps its settings.
    private static ObjectReader strictReader(ObjectMapper keycloak) {
        ObjectMapper mapper = keycloak.copy();
        mapper.setConfig(mapper.getDeserializationConfig().without(MapperFeature.ALLOW_COERCION_OF_SCALARS));
        mapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        SimpleModule module = new SimpleModule().addDeserializer(Number.class, new ExactNumber())
                .addDeserializer(LocalDate.class, new StrictDate());
        module.setDeserializerModifier(new BeanDeserializerModifier() {
            @Override
            public JsonDeserializer<?> modifyDeserializer(DeserializationConfig config, BeanDescription description,
                    JsonDeserializer<?> deserializer) {
                Class<?> type = deserializer.handledType();
                if (ExtensionId.class.isAssignableFrom(description.getBeanClass())) {
                    return new StrictIdDeserializer(deserializer);
                }
                return type != null && type.isPrimitive() ? new NotNull(deserializer) : deserializer;
            }
        });
        mapper.registerModule(module);
        return mapper.reader();
    }

    // For a value with no type, such as a value of attributes. A stored value reads back from JSON as a Double, so
    // such a decimal compares equal to it. Keycloak would read 1e400 as infinity, and no definition takes a BigDecimal.
    private static final class ExactNumber extends StdScalarDeserializer<Number> {

        private static final long serialVersionUID = 1L;

        ExactNumber() {
            super(Number.class);
        }

        @Override
        public Number deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            if (p.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return p.getNumberValue();
            }
            if (!p.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
                return (Number) ctxt.handleUnexpectedToken(Number.class, p);
            }
            BigDecimal value = p.getDecimalValue();
            return JsonNumbers.sameDouble(value).<Number>map(nearest -> nearest).orElse(value);
        }
    }

    private static final class StrictDate extends StdScalarDeserializer<LocalDate> {

        private static final long serialVersionUID = 1L;

        StrictDate() {
            super(LocalDate.class);
        }

        @Override
        public LocalDate deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            if (!p.hasToken(JsonToken.VALUE_STRING)) {
                throw ctxt.wrongTokenException(p, LocalDate.class, JsonToken.VALUE_STRING, "A date is a text.");
            }
            String text = p.getText();
            try {
                return Checks.inRange(LocalDate.parse(text));
            } catch (DateTimeException e) {
                throw ctxt.weirdStringException(text, LocalDate.class, e.getMessage());
            }
        }
    }

    // FAIL_ON_NULL_FOR_PRIMITIVES would also reject a primitive that a body leaves out, such as dryRun of an import.
    private static final class NotNull extends DelegatingDeserializer {

        private static final long serialVersionUID = 1L;

        NotNull(JsonDeserializer<?> deserializer) {
            super(deserializer);
        }

        @Override
        protected JsonDeserializer<?> newDelegatingInstance(JsonDeserializer<?> deserializer) {
            return new NotNull(deserializer);
        }

        @Override
        public Object getNullValue(DeserializationContext ctxt) throws JsonMappingException {
            return ctxt.reportInputMismatch(this, "Cannot map `null` into type %s", handledType().getName());
        }
    }

    // The path and the text of a value of the type that the reader of that type did not take.
    private static Optional<Map.Entry<String, String>> rejectedText(JsonProcessingException error, Class<?> type) {
        if (error instanceof InvalidFormatException format && format.getTargetType() != null
                && type.isAssignableFrom(format.getTargetType())) {
            return Optional.of(Map.entry(pathOf(format.getPath()), String.valueOf(format.getValue())));
        }
        return Optional.empty();
    }

    /**
     * The field of a date or an ID that is an empty text or a text of only spaces, as {@link String#isBlank()} says.
     *
     * @param error an error of Jackson
     * @return the params of {@code invalid.blank}, or empty for another error
     */
    static Optional<Map<String, String>> blankText(JsonProcessingException error) {
        return rejectedText(error, LocalDate.class).or(() -> rejectedText(error, ExtensionId.class))
                .filter(text -> text.getValue().isBlank())
                .map(text -> Map.of("field", text.getKey()));
    }

    /**
     * The field and the text of a date that is not blank and not in the form or the range of a date.
     *
     * @param error an error of Jackson
     * @return the params of {@code invalid.date}, or empty for another error
     */
    static Optional<Map<String, String>> badDate(JsonProcessingException error) {
        return rejectedText(error, LocalDate.class).filter(date -> !date.getValue().isBlank())
                .map(date -> Map.of("field", date.getKey(), "value", date.getValue()));
    }

    /**
     * The field and the text of an ID that is not blank and not in the form of an ID that the extension makes.
     *
     * @param error an error of Jackson
     * @return the params of {@code invalid.id}, or empty for another error
     */
    static Optional<Map<String, String>> badId(JsonProcessingException error) {
        return rejectedText(error, ExtensionId.class).filter(id -> !id.getValue().isBlank())
                .map(id -> Map.of("field", id.getKey(), "value", id.getValue()));
    }

    /**
     * The field and the JSON type of a value of another JSON type than its field.
     *
     * @param error an error of Jackson
     * @return the params of {@code invalid.type}, or empty for another error
     */
    static Optional<Map<String, String>> wrongType(JsonProcessingException error) {
        if (!(error instanceof MismatchedInputException mismatch) || error instanceof UnrecognizedPropertyException) {
            return Optional.empty();
        }
        String field = mismatch.getPath().isEmpty() ? "body" : pathOf(mismatch.getPath());
        return jsonType(mismatch.getTargetType()).map(type -> Map.of("field", field, "type", type));
    }

    // The type names of the OpenAPI document.
    private static Optional<String> jsonType(Class<?> target) {
        if (target == null) {
            return Optional.empty();
        }
        Class<?> type = target.isPrimitive() ? ClassUtil.wrapperType(target) : target;
        if (type == Boolean.class) {
            return Optional.of("boolean");
        }
        if (type == Integer.class || type == Long.class) {
            return Optional.of("integer");
        }
        if (Number.class.isAssignableFrom(type)) {
            return Optional.of("number");
        }
        if (type == String.class || type == LocalDate.class || ExtensionId.class.isAssignableFrom(type)) {
            return Optional.of("string");
        }
        if (Collection.class.isAssignableFrom(type)) {
            return Optional.of("array");
        }
        if (Map.class.isAssignableFrom(type) || type.isRecord()) {
            return Optional.of("object");
        }
        return Optional.empty();
    }

    /**
     * The field and the limits of a whole number outside the range of its field.
     *
     * @param error an error of Jackson
     * @return the params of {@code invalid.out_of_range}, or empty for another error
     */
    static Optional<Map<String, String>> outOfRange(JsonProcessingException error) {
        if (error instanceof JsonMappingException mapping) {
            for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof InputCoercionException coercion && LIMITS.containsKey(coercion.getTargetType())) {
                    List<String> limits = LIMITS.get(coercion.getTargetType());
                    return Optional.of(Map.of("field", pathOf(mapping.getPath()), "min", limits.get(0),
                            "max", limits.get(1)));
                }
            }
        }
        return Optional.empty();
    }

    // The path of a number that is longer than Jackson reads, whatever its field. The parser is still at the number.
    private static Optional<String> longNumber(JsonParser parser, Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            // Jackson tells this error apart only by its text.
            if (cause instanceof StreamConstraintsException limit
                    && limit.getOriginalMessage().startsWith("Number value length")) {
                return Optional.of(pathOf(parser.getParsingContext()));
            }
        }
        return Optional.empty();
    }

    // The path of a decimal number whose exponent is beyond what a BigDecimal holds. The parser is still at the number.
    private static Optional<String> unreadableNumber(JsonParser parser, Throwable error) {
        if (!parser.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
            return Optional.empty();
        }
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof NumberFormatException) {
                return Optional.of(pathOf(parser.getParsingContext()));
            }
        }
        return Optional.empty();
    }

    // The path of the key that the parser read twice in one object, such as orgUnits[1].names.ja.
    private static Optional<String> duplicateKey(JsonParser parser, Throwable error) {
        JsonStreamContext context = parser.getParsingContext();
        // Jackson tells this error apart only by its text.
        String duplicate = "Duplicate field '" + context.getCurrentName() + "'";
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof JsonParseException parse && duplicate.equals(parse.getOriginalMessage())) {
                return Optional.of(pathOf(context));
            }
        }
        return Optional.empty();
    }

    private static String pathOf(JsonStreamContext context) {
        String path = "";
        for (JsonStreamContext part = context; !part.inRoot(); part = part.getParent()) {
            String step = part.inArray() ? "[" + part.getCurrentIndex() + "]" : part.getCurrentName();
            path = path.isEmpty() || path.startsWith("[") ? step + path : step + "." + path;
        }
        return path;
    }

    private static String pathOf(List<JsonMappingException.Reference> references) {
        StringBuilder path = new StringBuilder();
        for (JsonMappingException.Reference reference : references) {
            if (reference.getFieldName() == null) {
                path.append('[').append(reference.getIndex()).append(']');
            } else {
                path.append(path.isEmpty() ? "" : ".").append(reference.getFieldName());
            }
        }
        return path.toString();
    }
}
