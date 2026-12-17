package net.exoego.keycloak.fuhito.keycloak;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.exc.InputCoercionException;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.module.SimpleModule;
import jakarta.ws.rs.core.MediaType;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.service.ImportDocument;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.RealmRepresentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonBodyReaderTest {

    record Row(String id, Map<String, Map<String, String>> names) {
    }

    record Body(String primaryLanguage, Map<String, Map<String, String>> names, List<Row> rows) {
    }

    record Values(String code, Integer displayOrder, long version, boolean head, Boolean active,
            BigDecimal workPercent, List<String> ids, Map<String, Row> rows, Map<String, Object> attributes) {
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Record readBody(String json) throws Exception {
        return new JsonBodyReader().readFrom((Class) Body.class, Body.class, new Annotation[0],
                MediaType.APPLICATION_JSON_TYPE, null, new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void readsOnlyTheRecordsOfTheExtension() {
        var reader = new JsonBodyReader();

        assertTrue(reader.isReadable(Body.class, Body.class, null, MediaType.APPLICATION_JSON_TYPE));
        assertFalse(reader.isReadable(RealmRepresentation.class, RealmRepresentation.class, null,
                MediaType.APPLICATION_JSON_TYPE));
    }

    @Test
    void readsABodyWithEachKeyOnce() throws Exception {
        assertEquals(new Body("ja", Map.of("ja", Map.of("name", "甲")), List.of(new Row("r", null))),
                readBody("{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"甲\"}}, "
                        + "\"rows\": [{\"id\": \"r\"}]}"));
        assertNull(readBody(""));
        assertNull(readBody(" \n"));
        assertNull(readBody("null"));
    }

    private static Values readValues(String json) throws Exception {
        return JsonBodyReader.READER.forType(Values.class).readValue(json);
    }

    // The error itself needs the server of Keycloak to answer, as for a key twice or a key that the body does not
    // have. The integration tests have it.
    private static Map<String, String> wrongType(String json) {
        JsonProcessingException error = assertThrows(JsonProcessingException.class, () -> readValues(json));
        return JsonBodyReader.wrongType(error).orElseThrow(() -> new AssertionError(error));
    }

    private static Map<String, String> expectedType(String field, String type) {
        return Map.of("field", field, "type", type);
    }

    @Test
    void aValueOfAnotherJsonTypeFails() {
        assertEquals(expectedType("displayOrder", "integer"), wrongType("{\"displayOrder\": 3.7}"));
        assertEquals(expectedType("displayOrder", "integer"), wrongType("{\"displayOrder\": 3.0}"));
        assertEquals(expectedType("displayOrder", "integer"), wrongType("{\"displayOrder\": \"3\"}"));
        assertEquals(expectedType("displayOrder", "integer"), wrongType("{\"displayOrder\": \"\"}"));
        assertEquals(expectedType("displayOrder", "integer"), wrongType("{\"displayOrder\": true}"));
        assertEquals(expectedType("version", "integer"), wrongType("{\"version\": 2.5}"));
        assertEquals(expectedType("version", "integer"), wrongType("{\"version\": null}"));
        assertEquals(expectedType("head", "boolean"), wrongType("{\"head\": 1}"));
        assertEquals(expectedType("head", "boolean"), wrongType("{\"head\": null}"));
        assertEquals(expectedType("active", "boolean"), wrongType("{\"active\": \"false\"}"));
        assertEquals(expectedType("active", "boolean"), wrongType("{\"active\": 0}"));
        assertEquals(expectedType("code", "string"), wrongType("{\"code\": 123}"));
        assertEquals(expectedType("code", "string"), wrongType("{\"code\": 1.5}"));
        assertEquals(expectedType("code", "string"), wrongType("{\"code\": true}"));
        assertEquals(expectedType("code", "string"), wrongType("{\"code\": [\"a\"]}"));
        assertEquals(expectedType("code", "string"), wrongType("{\"code\": {}}"));
        assertEquals(expectedType("workPercent", "number"), wrongType("{\"workPercent\": \"50\"}"));
        assertEquals(expectedType("workPercent", "number"), wrongType("{\"workPercent\": true}"));
        assertEquals(expectedType("ids", "array"), wrongType("{\"ids\": \"a\"}"));
        assertEquals(expectedType("ids[1]", "string"), wrongType("{\"ids\": [\"a\", 2]}"));
        assertEquals(expectedType("rows", "object"), wrongType("{\"rows\": []}"));
        assertEquals(expectedType("rows.r", "object"), wrongType("{\"rows\": {\"r\": \"x\"}}"));
        assertEquals(expectedType("rows.r.id", "string"), wrongType("{\"rows\": {\"r\": {\"id\": 1}}}"));
        assertEquals(expectedType("attributes", "object"), wrongType("{\"attributes\": \"\"}"));
        assertEquals(expectedType("body", "object"), wrongType("[]"));
    }

    private static Map<String, String> outOfRange(Class<?> type, String json) {
        JsonProcessingException error = assertThrows(JsonProcessingException.class,
                () -> JsonBodyReader.READER.forType(type).readValue(json));
        return JsonBodyReader.outOfRange(error).orElseThrow(() -> new AssertionError(error));
    }

    private static Map<String, String> expectedRange(String field, long min, long max) {
        return Map.of("field", field, "min", Long.toString(min), "max", Long.toString(max));
    }

    record Numbers(Integer displayOrder, int primitive, Long version, long count, List<Integer> orders,
            Map<String, Numbers> rows, byte small) {
    }

    @Test
    void aWholeNumberOutsideTheRangeOfItsFieldFails() {
        int min = Integer.MIN_VALUE;
        int max = Integer.MAX_VALUE;
        assertEquals(expectedRange("displayOrder", min, max),
                outOfRange(Numbers.class, "{\"displayOrder\": 2147483648}"));
        assertEquals(expectedRange("displayOrder", min, max),
                outOfRange(Numbers.class, "{\"displayOrder\": -2147483649}"));
        assertEquals(expectedRange("displayOrder", min, max),
                outOfRange(Numbers.class, "{\"displayOrder\": 99999999999999999999999}"));
        assertEquals(expectedRange("primitive", min, max), outOfRange(Numbers.class, "{\"primitive\": 2147483648}"));
        assertEquals(expectedRange("orders[1]", min, max), outOfRange(Numbers.class, "{\"orders\": [1, 2147483648]}"));
        assertEquals(expectedRange("rows.r.displayOrder", min, max),
                outOfRange(Numbers.class, "{\"rows\": {\"r\": {\"displayOrder\": -2147483649}}}"));
        assertEquals(expectedRange("version", Long.MIN_VALUE, Long.MAX_VALUE),
                outOfRange(Numbers.class, "{\"version\": 9223372036854775808}"));
        assertEquals(expectedRange("count", Long.MIN_VALUE, Long.MAX_VALUE),
                outOfRange(Numbers.class, "{\"count\": -9223372036854775809}"));
        assertEquals(expectedRange("rows[0].displayOrder", min, max), outOfRange(Rows.class,
                "{\"rows\": [{\"displayOrder\": 2147483648}]}"));
    }

    record Rows(List<Numbers> rows) {
    }

    @Test
    void otherErrorsAreNotOutOfRange() {
        // No body has a byte. Jackson fails it with the same error, and the reader passes it to Keycloak.
        JsonProcessingException small = assertThrows(JsonProcessingException.class,
                () -> JsonBodyReader.READER.forType(Numbers.class).readValue("{\"small\": 300}"));
        assertTrue(small.getCause() instanceof InputCoercionException, small.toString());
        assertTrue(JsonBodyReader.outOfRange(small).isEmpty(), small.toString());
        JsonProcessingException type = assertThrows(JsonProcessingException.class,
                () -> JsonBodyReader.READER.forType(Numbers.class).readValue("{\"version\": \"1\"}"));
        assertTrue(JsonBodyReader.outOfRange(type).isEmpty(), type.toString());
        JsonProcessingException syntax = assertThrows(JsonProcessingException.class,
                () -> JsonBodyReader.READER.forType(Numbers.class).readValue("{\"version\": "));
        assertTrue(JsonBodyReader.outOfRange(syntax).isEmpty(), syntax.toString());
    }

    @Test
    void aWholeNumberAtTheLimitsOfItsFieldIsRead() throws Exception {
        assertEquals(new Numbers(Integer.MAX_VALUE, Integer.MIN_VALUE, Long.MIN_VALUE, Long.MAX_VALUE, null, null,
                (byte) 0), JsonBodyReader.READER.forType(Numbers.class).readValue("{\"displayOrder\": 2147483647, "
                + "\"primitive\": -2147483648, \"version\": -9223372036854775808, \"count\": 9223372036854775807}"));
    }

    @Test
    void aValueOfTheJsonTypeOfItsFieldIsRead() throws Exception {
        assertEquals(new Values("c", 3, 2, true, false, new BigDecimal("80.0"), List.of("a"),
                        Map.of("r", new Row("1", null)), Map.of("n", "3", "b", true)),
                readValues("{\"code\": \"c\", \"displayOrder\": 3, \"version\": 2, \"head\": true, \"active\": false, "
                        + "\"workPercent\": 80.0, \"ids\": [\"a\"], \"rows\": {\"r\": {\"id\": \"1\"}}, "
                        + "\"attributes\": {\"n\": \"3\", \"b\": true}}"));
        assertEquals(new BigDecimal("50"), readValues("{\"workPercent\": 50}").workPercent());
        assertEquals(new BigDecimal("80.00"), readValues("{\"workPercent\": 80.00}").workPercent());
        assertEquals(new Values(null, null, 0, false, null, null, null, null, null), readValues("{}"));
        assertEquals(new Values(null, null, 0, false, null, null, null, null, null),
                readValues("{\"code\": null, \"displayOrder\": null, \"active\": null, \"ids\": null}"));
    }

    record Dates(LocalDate validFrom, List<LocalDate> dates, Map<String, Dates> rows) {
    }

    private static Dates readDates(String json) throws Exception {
        return JsonBodyReader.READER.forType(Dates.class).readValue(json);
    }

    private static Map<String, String> badDate(String json) {
        JsonProcessingException error = assertThrows(JsonProcessingException.class, () -> readDates(json));
        return JsonBodyReader.badDate(error).orElseThrow(() -> new AssertionError(error));
    }

    @Test
    void aDateIsADayOfTheCalendarInTheFormAndTheRangeOfAQuery() throws Exception {
        for (String bad : List.of("x", "2026-13-01", "2026-02-29", "2026-4-1", "20260401", "2026/04/01",
                "2026-04-01T00:00", "2026-04-01T10:00:00Z", " 2026-04-01", "2026-04-01 ", "+2026-04-01",
                "２０２６-04-01", "0000-12-31", "10000-01-01", "+10000-01-01", "-0001-01-01")) {
            assertEquals(Map.of("field", "validFrom", "value", bad), badDate("{\"validFrom\": \"" + bad + "\"}"), bad);
        }
        assertEquals(Map.of("field", "dates[1]", "value", "x"), badDate("{\"dates\": [\"2026-04-01\", \"x\"]}"));
        assertEquals(Map.of("field", "rows.r.validFrom", "value", "x"),
                badDate("{\"rows\": {\"r\": {\"validFrom\": \"x\"}}}"));
        assertEquals(new Dates(Checks.FIRST_DATE, List.of(LocalDate.of(2028, 2, 29), Checks.LAST_DATE), null),
                readDates("{\"validFrom\": \"0001-01-01\", \"dates\": [\"2028-02-29\", \"9999-12-31\"]}"));
        assertEquals(new Dates(null, null, null), readDates("{\"validFrom\": null}"));
    }

    // As a text of another field, and as a date of a query.
    @Test
    void aDateOfOnlySpacesIsBlank() {
        for (String blank : List.of("", " ", "\\t", "\u3000")) {
            JsonProcessingException error = assertThrows(JsonProcessingException.class,
                    () -> readDates("{\"rows\": {\"r\": {\"validFrom\": \"" + blank + "\"}}}"));
            assertEquals(Optional.of(Map.of("field", "rows.r.validFrom")), JsonBodyReader.blankText(error), blank);
            assertEquals(Optional.empty(), JsonBodyReader.badDate(error), blank);
        }
        JsonProcessingException spaced = assertThrows(JsonProcessingException.class,
                () -> readDates("{\"validFrom\": \" 2026-04-01\"}"));
        assertEquals(Optional.empty(), JsonBodyReader.blankText(spaced));
    }

    @Test
    void aDateOfAnotherJsonTypeFails() {
        for (String value : List.of("[2026, 4, 1]", "20260401", "true", "{}")) {
            JsonProcessingException error = assertThrows(JsonProcessingException.class,
                    () -> readDates("{\"validFrom\": " + value + "}"));
            assertEquals(Optional.of(expectedType("validFrom", "string")), JsonBodyReader.wrongType(error), value);
            assertEquals(Optional.empty(), JsonBodyReader.badDate(error), value);
            assertEquals(Optional.empty(), JsonBodyReader.blankText(error), value);
        }
    }

    record Ids(OrgUnitId orgUnitId, List<PersonId> people, Map<String, Ids> rows) {
    }

    private static final String ID = "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e";

    private static Ids readIds(String json) throws Exception {
        return JsonBodyReader.READER.forType(Ids.class).readValue(json);
    }

    private static JsonProcessingException idFailure(String json) {
        return assertThrows(JsonProcessingException.class, () -> readIds(json));
    }

    @Test
    void anIdIsTheTextOfAUuidInLowerCase() throws Exception {
        for (String bad : List.of("x", ID.toUpperCase(Locale.ROOT), "{" + ID + "}", ID.replace("-", ""), " " + ID,
                ID + " ", "1-2-3-4-5", ID.substring(1), ID + "0", ID.replace('-', '_'), ID.replace('e', 'g'),
                "９" + ID.substring(1))) {
            assertEquals(Optional.of(Map.of("field", "orgUnitId", "value", bad)),
                    JsonBodyReader.badId(idFailure("{\"orgUnitId\": \"" + bad + "\"}")), bad);
        }
        assertEquals(Optional.of(Map.of("field", "people[1]", "value", "x")),
                JsonBodyReader.badId(idFailure("{\"people\": [\"" + ID + "\", \"x\"]}")));
        assertEquals(Optional.of(Map.of("field", "rows.r.orgUnitId", "value", "x")),
                JsonBodyReader.badId(idFailure("{\"rows\": {\"r\": {\"orgUnitId\": \"x\"}}}")));
        assertEquals(new Ids(new OrgUnitId(ID), List.of(new PersonId(ID)), null),
                readIds("{\"orgUnitId\": \"" + ID + "\", \"people\": [\"" + ID + "\"]}"));
        assertEquals(new Ids(null, null, null), readIds("{\"orgUnitId\": null}"));
    }

    // As a text of another field, and as an ID of a query.
    @Test
    void anIdOfOnlySpacesIsBlank() {
        for (String blank : List.of("", " ", "\\t", "\u3000")) {
            JsonProcessingException error = idFailure("{\"rows\": {\"r\": {\"orgUnitId\": \"" + blank + "\"}}}");
            assertEquals(Optional.of(Map.of("field", "rows.r.orgUnitId")), JsonBodyReader.blankText(error), blank);
            assertEquals(Optional.empty(), JsonBodyReader.badId(error), blank);
        }
    }

    @Test
    void anIdOfAnotherJsonTypeFails() {
        for (String value : List.of("[\"" + ID + "\"]", "5", "true", "{\"value\": \"" + ID + "\"}")) {
            JsonProcessingException error = idFailure("{\"orgUnitId\": " + value + "}");
            assertEquals(Optional.of(expectedType("orgUnitId", "string")), JsonBodyReader.wrongType(error), value);
            assertEquals(Optional.empty(), JsonBodyReader.badId(error), value);
            assertEquals(Optional.empty(), JsonBodyReader.blankText(error), value);
        }
    }

    // Jackson can give an error of a format that names no type. It is no error of a date or an ID.
    @Test
    void anErrorOfAFormatWithNoTypeIsNoBadDateOrId() {
        InvalidFormatException error = new InvalidFormatException(null, "bad", "x", null);

        assertEquals(Optional.empty(), JsonBodyReader.blankText(error));
        assertEquals(Optional.empty(), JsonBodyReader.badDate(error));
        assertEquals(Optional.empty(), JsonBodyReader.badId(error));
    }

    // Jackson makes a copy of a reader for a property when the property needs one of its own. The copy keeps the check.
    @Test
    @SuppressWarnings("unchecked")
    void aCopyOfTheReaderOfAnIdChecksTheFormToo() throws Exception {
        JsonDeserializer<OrgUnitId> plain = new StdDeserializer<>(OrgUnitId.class) {
            @Override
            public OrgUnitId deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
                return new OrgUnitId(p.getText());
            }
        };
        var copy = (JsonDeserializer<OrgUnitId>) new StrictIdDeserializer(plain).newDelegatingInstance(plain);
        ObjectMapper mapper = new ObjectMapper().registerModule(new SimpleModule().addDeserializer(OrgUnitId.class,
                copy));

        assertEquals(new OrgUnitId(ID), mapper.readValue('"' + ID + '"', OrgUnitId.class));
        assertThrows(InvalidFormatException.class, () -> mapper.readValue("\"nope\"", OrgUnitId.class));
    }

    // A decimal that a double gives back the same is a Double, as Keycloak reads it. Another one stays as written.
    @Test
    void aNumberOfAValueWithNoTypeIsReadAsWritten() throws Exception {
        Map<String, Object> attributes = readValues("{\"attributes\": {\"a\": 0.1, \"b\": 50.000000000000001, "
                + "\"c\": 1e400, \"d\": -1e-400, \"e\": 7, \"f\": 9007199254740993, \"g\": [2.5, 1e400], "
                + "\"h\": 1.7976931348623157e308}}").attributes();

        assertEquals(0.1, attributes.get("a"));
        assertEquals(new BigDecimal("50.000000000000001"), attributes.get("b"));
        assertEquals(new BigDecimal("1e400"), attributes.get("c"));
        assertEquals(new BigDecimal("-1e-400"), attributes.get("d"));
        assertEquals(7, attributes.get("e"));
        assertEquals(9007199254740993L, attributes.get("f"));
        assertEquals(List.of(2.5, new BigDecimal("1e400")), attributes.get("g"));
        assertEquals(Double.MAX_VALUE, attributes.get("h"));
    }

    // A row of an import is read as a tree first, which holds a decimal as written too.
    @Test
    void aRowOfAnImportReadsADecimalAsWritten() throws Exception {
        ImportDocument document = JsonBodyReader.READER.forType(ImportDocument.class).readValue("""
                {"orgUnits": [{"externalId": "W", "attributes": {"beds": 0.1, "floor": 1e400}}],
                 "periodsOfService": [{"externalId": "E1", "workPercent": 50.000000000000001}],
                 "assignments": [{"externalId": "A1", "allocationPercent": 50.10}]}
                """);

        assertEquals(Map.of("beds", 0.1, "floor", new BigDecimal("1e400")),
                document.orgUnits().getFirst().attributes());
        assertEquals(new BigDecimal("50.000000000000001"), document.periodsOfService().getFirst().workPercent());
        assertEquals("50.10", document.assignments().getFirst().allocationPercent().toString());
    }
}
