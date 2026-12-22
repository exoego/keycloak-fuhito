package net.exoego.keycloak.fuhito.keycloak;

import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.rest.FuhitoResource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryParameterFilterTest {

    static class Endpoints {

        @GET
        public String readOne(@PathParam("id") String id, @QueryParam("asOf") LocalDate asOf,
                @QueryParam("max") Integer max) {
            return id + asOf + max;
        }

        @GET
        public String listMany(@QueryParam("first") Integer first, @QueryParam("after") Long after,
                @QueryParam("count") int count, @QueryParam("size") long size, @QueryParam("roots") boolean roots) {
            return first + " " + after + " " + count + " " + size + " " + roots;
        }

        @GET
        public String searchText(@QueryParam("q") String q, @QueryParam("lateral") Boolean lateral,
                @QueryParam("on") LocalDate on, @QueryParam("day") DayOfWeek day) {
            return q + lateral + on + day;
        }

        @POST
        public String writeBody(@QueryParam("dryRun") boolean dryRun, String body) {
            return dryRun + body;
        }

        @DELETE
        public String removeVersion(@QueryParam("version") Long version) {
            return String.valueOf(version);
        }

        @GET
        public String listOfTitle(@QueryParam("jobTitle") JobTitleCode jobTitle) {
            return String.valueOf(jobTitle);
        }

        @GET
        public String listOfUnit(@QueryParam("orgUnitId") OrgUnitId orgUnitId) {
            return String.valueOf(orgUnitId);
        }
    }

    private static Method endpointNamed(String name) throws Exception {
        for (Method method : Endpoints.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return method;
            }
        }
        throw new NoSuchMethodException(name);
    }

    @Test
    void aMethodTakesItsQueryParametersAndAWriteAlsoTheChangeOrder() throws Exception {
        assertEquals(Map.of("asOf", LocalDate.class, "max", Integer.class),
                QueryParameterFilter.takenParameters(endpointNamed("readOne")));
        assertEquals(Map.of("dryRun", boolean.class, "changeOrder", ChangeOrderId.class),
                QueryParameterFilter.takenParameters(endpointNamed("writeBody")));
        assertEquals(Map.of("version", Long.class, "changeOrder", ChangeOrderId.class),
                QueryParameterFilter.takenParameters(endpointNamed("removeVersion")));
    }

    @Test
    void namesTheFirstParameterThatTheMethodCannotTake() throws Exception {
        Method read = endpointNamed("readOne");

        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(read, Map.of()));
        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(read, Map.of("asOf", List.of("2026-04-01"),
                "max", List.of("1000"))));
        assertEquals(fieldProblem(QueryParameterFilter.BLANK, "asOf"),
                QueryParameterFilter.firstProblem(read, Map.of("asOf", List.of(""))));
        assertEquals(fieldProblem(QueryParameterFilter.UNKNOWN, "asof"),
                QueryParameterFilter.firstProblem(read, Map.of("asof", List.of("2026-04-01"))));
        assertEquals(fieldProblem(QueryParameterFilter.TWICE, "asOf"),
                QueryParameterFilter.firstProblem(read, Map.of("asOf", List.of("2026-04-01", "2026-04-01"))));
        assertEquals(fieldProblem(QueryParameterFilter.UNKNOWN, "changeOrder"),
                QueryParameterFilter.firstProblem(read, Map.of("changeOrder", List.of("x"))));
        assertEquals(fieldProblem(QueryParameterFilter.TWICE, "asOf"),
                QueryParameterFilter.firstProblem(read, Map.of("max", List.of("1", "2"), "asOf", List.of("a", "b"))));
        assertEquals(fieldProblem(QueryParameterFilter.TWICE, "max"),
                QueryParameterFilter.firstProblem(read, Map.of("max", List.of("abc", "abc"))));
        assertEquals(fieldProblem(QueryParameterFilter.UNKNOWN, "asof"),
                QueryParameterFilter.firstProblem(read, Map.of("max", List.of("abc"), "asof", List.of("x"))));
    }

    private static Optional<QueryParameterFilter.Problem> fieldProblem(String code, String field) {
        return Optional.of(new QueryParameterFilter.Problem(code, Map.of("field", field)));
    }

    private static Optional<QueryParameterFilter.Problem> notWhole(String field) {
        return Optional.of(new QueryParameterFilter.Problem(QueryParameterFilter.TYPE,
                Map.of("field", field, "type", "integer")));
    }

    private static Optional<QueryParameterFilter.Problem> notBoolean(String field) {
        return Optional.of(new QueryParameterFilter.Problem(QueryParameterFilter.TYPE,
                Map.of("field", field, "type", "boolean")));
    }

    private static Optional<QueryParameterFilter.Problem> outOfRange(String field, long min, long max) {
        return Optional.of(new QueryParameterFilter.Problem(QueryParameterFilter.OUT_OF_RANGE,
                Map.of("field", field, "min", Long.toString(min), "max", Long.toString(max))));
    }

    @Test
    void aWholeNumberHasTheFormOfJson() throws Exception {
        Method read = endpointNamed("readOne");

        for (String bad : List.of("", "abc", "1.5", "1e2", "1.0", "+5", " 5", "5 ", "\uFF15", "\u0665", "007", "-",
                "0x10", "1_000", "--1")) {
            assertEquals(notWhole("max"), QueryParameterFilter.firstProblem(read, Map.of("max", List.of(bad))), bad);
        }
        assertEquals(notWhole("first"),
                QueryParameterFilter.firstProblem(endpointNamed("listMany"), Map.of("first", List.of(""))));
        assertEquals(notWhole("version"),
                QueryParameterFilter.firstProblem(endpointNamed("removeVersion"), Map.of("version", List.of("2e0"))));
        assertEquals(notWhole("count"),
                QueryParameterFilter.firstProblem(endpointNamed("listMany"), Map.of("count", List.of("x"))));
        assertEquals(notBoolean("roots"),
                QueryParameterFilter.firstProblem(endpointNamed("listMany"), Map.of("roots", List.of("1"))));
    }

    @Test
    void aBooleanIsTrueOrFalseAsInJson() throws Exception {
        Method write = endpointNamed("writeBody");
        Method search = endpointNamed("searchText");

        for (String bad : List.of("", "abc", "True", "TRUE", "False", "FALSE", "1", "0", "yes", "no", " true",
                "false ", "\"true\"", "t", "on")) {
            assertEquals(notBoolean("dryRun"), QueryParameterFilter.firstProblem(write, Map.of("dryRun", List.of(bad))),
                    bad);
            assertEquals(notBoolean("lateral"),
                    QueryParameterFilter.firstProblem(search, Map.of("lateral", List.of(bad))), bad);
        }
        for (String good : List.of("true", "false")) {
            assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(write, Map.of("dryRun", List.of(good))),
                    good);
            assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(search, Map.of("lateral", List.of(good))),
                    good);
        }
    }

    // A text of a body fails as blank when Checks.optionalText fails.
    @Test
    void aTextIsNotEmptyOrOnlySpacesAsInABody() throws Exception {
        Method search = endpointNamed("searchText");

        for (String text : List.of("", " ", "   ", "\t", "\n", "\r\n", "\u3000", "\u2003", " \t\u3000", "\u00A0",
                "\u2007", "\u202F", "x", " x ", "2026-04-01", "MONDAY")) {
            boolean blankInABody = blankInABody(text);
            assertEquals(blankInABody ? fieldProblem(QueryParameterFilter.BLANK, "q") : Optional.empty(),
                    QueryParameterFilter.firstProblem(search, Map.of("q", List.of(text))), text);
            // Any other text is a bad date, and most are no name of a day.
            if (blankInABody) {
                assertEquals(fieldProblem(QueryParameterFilter.BLANK, "day"),
                        QueryParameterFilter.firstProblem(search, Map.of("day", List.of(text))), text);
                assertEquals(fieldProblem(QueryParameterFilter.BLANK, "on"),
                        QueryParameterFilter.firstProblem(search, Map.of("on", List.of(text))), text);
            }
        }
        assertEquals(fieldProblem(QueryParameterFilter.BLANK, "q"),
                QueryParameterFilter.firstProblem(search, Map.of("q", List.of(" "))));
        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(search, Map.of("q", List.of("\u00A0"))));
    }

    private static boolean blankInABody(String text) {
        try {
            Checks.optionalText("field", text);
            return false;
        } catch (FuhitoException e) {
            return e.errorCode().equals("invalid.blank");
        }
    }

    // A date of a body fails the same way.
    @Test
    void aDateIsADayOfTheCalendarInTheFormAndTheRangeOfABody() throws Exception {
        Method read = endpointNamed("readOne");
        Method search = endpointNamed("searchText");

        for (String bad : List.of("x", "2026-13-01", "2026-02-29", "2026-4-1", "20260401", "2026/04/01",
                "2026-04-01T00:00", " 2026-04-01", "2026-04-01 ", "+2026-04-01", "２０２６-04-01",
                "0000-12-31", "10000-01-01", "+10000-01-01", "-0001-01-01")) {
            assertEquals(Optional.of(new QueryParameterFilter.Problem("invalid.date", Map.of("field", "on",
                    "value", bad))), QueryParameterFilter.firstProblem(search, Map.of("on", List.of(bad))), bad);
        }
        for (String good : List.of("0001-01-01", "2028-02-29", "9999-12-31")) {
            assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(read, Map.of("asOf", List.of(good))),
                    good);
        }
    }

    // An ID of a body fails the same way.
    @Test
    void anIdIsTheTextOfAUuidInLowerCase() throws Exception {
        Method list = endpointNamed("listOfUnit");
        String id = "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e";

        for (String bad : List.of("x", id.toUpperCase(Locale.ROOT), "{" + id + "}", id.replace("-", ""), " " + id,
                "1-2-3-4-5", id + "0", "\u0000")) {
            assertEquals(Optional.of(new QueryParameterFilter.Problem("invalid.id", Map.of("field", "orgUnitId",
                    "value", bad))), QueryParameterFilter.firstProblem(list, Map.of("orgUnitId", List.of(bad))), bad);
        }
        assertEquals(Optional.of(new QueryParameterFilter.Problem("invalid.blank", Map.of("field", "orgUnitId"))),
                QueryParameterFilter.firstProblem(list, Map.of("orgUnitId", List.of(" "))));
        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(list, Map.of("orgUnitId", List.of(id))));
        // The change order of a write is an ID too.
        Method write = endpointNamed("writeBody");
        assertEquals(Optional.of(new QueryParameterFilter.Problem("invalid.id", Map.of("field", "changeOrder",
                "value", "x"))), QueryParameterFilter.firstProblem(write, Map.of("changeOrder", List.of("x"))));
        assertEquals(fieldProblem(QueryParameterFilter.BLANK, "changeOrder"),
                QueryParameterFilter.firstProblem(write, Map.of("changeOrder", List.of(" "))));
        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(write, Map.of("changeOrder", List.of(id))));
    }

    @Test
    void aWholeNumberIsInsideTheLimitsOfTheDocument() throws Exception {
        Method read = endpointNamed("readOne");
        Method list = endpointNamed("listMany");
        Method remove = endpointNamed("removeVersion");

        assertEquals(outOfRange("max", 0, 1000),
                QueryParameterFilter.firstProblem(read, Map.of("max", List.of("1001"))));
        assertEquals(outOfRange("max", 0, 1000), QueryParameterFilter.firstProblem(read, Map.of("max", List.of("-1"))));
        assertEquals(outOfRange("max", 0, 1000),
                QueryParameterFilter.firstProblem(read, Map.of("max", List.of("99999999999999999999"))));
        assertEquals(outOfRange("first", 0, Integer.MAX_VALUE),
                QueryParameterFilter.firstProblem(list, Map.of("first", List.of("-1"))));
        assertEquals(outOfRange("first", 0, Integer.MAX_VALUE),
                QueryParameterFilter.firstProblem(list, Map.of("first", List.of("2147483648"))));
        assertEquals(outOfRange("after", 0, Long.MAX_VALUE),
                QueryParameterFilter.firstProblem(list, Map.of("after", List.of("-1"))));
        assertEquals(outOfRange("after", 0, Long.MAX_VALUE),
                QueryParameterFilter.firstProblem(list, Map.of("after", List.of("9223372036854775808"))));
        assertEquals(outOfRange("count", Integer.MIN_VALUE, Integer.MAX_VALUE),
                QueryParameterFilter.firstProblem(list, Map.of("count", List.of("-2147483649"))));
        assertEquals(outOfRange("version", Long.MIN_VALUE, Long.MAX_VALUE),
                QueryParameterFilter.firstProblem(remove, Map.of("version", List.of("9223372036854775808"))));

        for (String good : List.of("0", "-0", "1000")) {
            assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(read, Map.of("max", List.of(good))), good);
        }
        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(list, Map.of("first", List.of("2147483647"),
                "after", List.of("9223372036854775807"), "count", List.of("-2147483648"),
                "size", List.of("-9223372036854775808"))));
        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(list, Map.of("first", List.of("0"),
                "after", List.of("0"))));
        for (String good : List.of("-9223372036854775808", "-1", "9223372036854775807")) {
            assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(remove, Map.of("version", List.of(good))),
                    good);
        }
    }

    // A client that follows the document never gets the error.
    @Test
    void theOpenApiDocumentListsEveryQueryParameterThatEachEndpointTakes() throws Exception {
        Map<String, Method> endpoints = resourceEndpoints();
        Map<String, JsonNode> operations = apiOperations();
        JsonNode components = openApiDocument().get("components");

        for (Map.Entry<String, JsonNode> operation : operations.entrySet()) {
            String key = operation.getKey();
            Method method = endpoints.get(key);
            assertTrue(method != null, key);
            Set<String> query = new HashSet<>();
            for (JsonNode listed : operation.getValue().path("parameters")) {
                JsonNode parameter = resolveParameter(components, listed);
                if (parameter.get("in").asText().equals("query")) {
                    query.add(parameter.get("name").asText());
                }
            }
            assertEquals(QueryParameterFilter.takenParameters(method).keySet(), query, key);
            assertTrue(operation.getValue().get("responses").has("400"), key);
        }
        assertEquals(endpoints.keySet(), operations.keySet());
    }

    // The filter checks the limits that the document gives. A format with no minimum or maximum gives the limits of
    // its type.
    @Test
    void theOpenApiDocumentGivesTheLimitsOfEachWholeNumberThatTheFilterChecks() throws Exception {
        Map<String, Method> endpoints = resourceEndpoints();
        JsonNode components = openApiDocument().get("components");
        Set<String> numbers = new HashSet<>();

        for (Map.Entry<String, JsonNode> operation : apiOperations().entrySet()) {
            Map<String, Class<?>> taken = QueryParameterFilter.takenParameters(endpoints.get(operation.getKey()));
            for (JsonNode listed : operation.getValue().path("parameters")) {
                JsonNode parameter = resolveParameter(components, listed);
                if (!parameter.path("in").asText().equals("query")) {
                    continue;
                }
                String name = parameter.get("name").asText();
                String where = operation.getKey() + " " + name;
                JsonNode schema = parameter.get("schema");
                Optional<QueryParameterFilter.Limits> limits =
                        QueryParameterFilter.wholeNumberLimits(taken.get(name), name);
                assertEquals(schema.path("type").asText().equals("integer"), limits.isPresent(), where);
                if (limits.isPresent()) {
                    boolean int64 = schema.get("format").asText().equals("int64");
                    long min = schema.has("minimum") ? schema.get("minimum").asLong()
                            : int64 ? Long.MIN_VALUE : Integer.MIN_VALUE;
                    long max = schema.has("maximum") ? schema.get("maximum").asLong()
                            : int64 ? Long.MAX_VALUE : Integer.MAX_VALUE;
                    assertEquals(new QueryParameterFilter.Limits(min, max), limits.get(), where);
                    numbers.add(name);
                }
            }
        }
        assertEquals(Set.of("first", "max", "after", "version"), numbers);
    }

    // The filter checks each value by the type that the document gives.
    @Test
    void theOpenApiDocumentGivesTheTypeThatTheFilterChecks() throws Exception {
        Map<String, Method> endpoints = resourceEndpoints();
        JsonNode components = openApiDocument().get("components");
        Set<String> booleans = new HashSet<>();
        Set<String> dates = new HashSet<>();
        Set<String> ids = new HashSet<>();

        for (Map.Entry<String, JsonNode> operation : apiOperations().entrySet()) {
            Map<String, Class<?>> taken = QueryParameterFilter.takenParameters(endpoints.get(operation.getKey()));
            for (JsonNode listed : operation.getValue().path("parameters")) {
                JsonNode parameter = resolveParameter(components, listed);
                if (!parameter.get("in").asText().equals("query")) {
                    continue;
                }
                String name = parameter.get("name").asText();
                JsonNode schema = parameter.get("schema");
                if (schema.has("$ref")) {
                    schema = components.get("schemas").get(schemaName(schema));
                }
                // A list is one text with commas in a query.
                schema = schema.has("items") ? schema.get("items") : schema;
                assertEquals(schema.get("type").asText(), QueryParameterFilter.jsonType(taken.get(name)),
                        operation.getKey() + " " + name);
                if (schema.get("type").asText().equals("boolean")) {
                    booleans.add(name);
                }
                boolean date = schema.path("format").asText().equals("date");
                assertEquals(date, taken.get(name) == LocalDate.class, operation.getKey() + " " + name);
                if (date) {
                    dates.add(name);
                }
                boolean id = schema.path("format").asText().equals("uuid");
                assertEquals(id, ExtensionId.class.isAssignableFrom(taken.get(name)), operation.getKey() + " " + name);
                if (id) {
                    ids.add(name);
                }
            }
        }
        assertEquals(Set.of("asOf", "from", "to", "contractEndFrom", "contractEndTo", "effectiveDate"), dates);
        assertEquals(Set.of("orgUnitId", "personId", "employerId", "resourceId", "changeOrder"), ids);
        assertEquals(Set.of("dryRun", "roots", "nearest", "includePath", "includeInactive", "includeDescendants",
                "clearKeycloakName", "all", "replace", "seconded", "clearValues"),
                booleans);
    }

    private static JsonNode resolveParameter(JsonNode components, JsonNode listed) {
        return listed.has("$ref") ? components.get("parameters").get(schemaName(listed)) : listed;
    }

    private static String schemaName(JsonNode ref) {
        String path = ref.get("$ref").asText();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static JsonNode openApiDocument() throws Exception {
        return new ObjectMapper(new YAMLFactory()).readTree(new File(System.getProperty("openapi.document")));
    }

    // Each operation of the OpenAPI document by its HTTP method and path.
    static Map<String, JsonNode> apiOperations() throws Exception {
        JsonNode paths = openApiDocument().get("paths");
        Map<String, JsonNode> operations = new TreeMap<>();
        for (Map.Entry<String, JsonNode> path : paths.properties()) {
            for (Map.Entry<String, JsonNode> operation : path.getValue().properties()) {
                operations.put(operation.getKey().toUpperCase(Locale.ROOT) + " " + path.getKey(), operation.getValue());
            }
        }
        return operations;
    }

    // Each resource method of the extension by its HTTP method and path, as the OpenAPI document names them.
    static Map<String, Method> resourceEndpoints() {
        Map<String, Method> endpoints = new TreeMap<>();
        for (Method locator : FuhitoResource.class.getDeclaredMethods()) {
            Path path = locator.getAnnotation(Path.class);
            if (httpMethod(locator) != null) {
                endpoints.put(httpMethod(locator) + " /", locator);
            } else if (path != null) {
                for (Method method : locator.getReturnType().getDeclaredMethods()) {
                    String verb = httpMethod(method);
                    if (verb != null) {
                        Path below = method.getAnnotation(Path.class);
                        endpoints.put(verb + " /" + path.value() + (below == null ? "" : "/" + below.value()), method);
                    }
                }
            }
        }
        return endpoints;
    }

    private static String httpMethod(Method method) {
        for (Annotation annotation : method.getAnnotations()) {
            HttpMethod verb = annotation.annotationType().getAnnotation(HttpMethod.class);
            if (verb != null) {
                return verb.value();
            }
        }
        return null;
    }

    // A text of a body fails the same way.
    @Test
    void aConstantOfAnEnumHasItsExactName() throws Exception {
        Method search = endpointNamed("searchText");

        for (String bad : List.of("x", "monday", " MONDAY", "0")) {
            assertEquals(Optional.of(new QueryParameterFilter.Problem("invalid.choice", Map.of("field", "day",
                    "value", bad))), QueryParameterFilter.firstProblem(search, Map.of("day", List.of(bad))), bad);
        }
        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(search, Map.of("day", List.of("MONDAY"))));
    }

    @Test
    void aCodeHasTheFormOfABody() throws Exception {
        Method list = endpointNamed("listOfTitle");

        assertEquals(fieldProblem("invalid.code", "jobTitle"),
                QueryParameterFilter.firstProblem(list, Map.of("jobTitle", List.of("a b"))));
        assertEquals(fieldProblem(QueryParameterFilter.BLANK, "jobTitle"),
                QueryParameterFilter.firstProblem(list, Map.of("jobTitle", List.of(" "))));
        assertEquals(Optional.empty(), QueryParameterFilter.firstProblem(list, Map.of("jobTitle", List.of("nurse"))));
    }

    // JAX-RS makes the value with the constructor, so the filter must refuse each text that the constructor refuses.
    @Test
    void theFilterKnowsTheFormOfEachTypeThatAnEndpointTakes() {
        Set<Class<?>> anyText = Set.of(String.class, UserId.class);
        Set<Class<?>> unknown = new HashSet<>();
        for (Method method : resourceEndpoints().values()) {
            unknown.addAll(QueryParameterFilter.takenParameters(method).values());
        }
        assertTrue(unknown.contains(JobTitleCode.class));
        unknown.removeIf(type -> !QueryParameterFilter.jsonType(type).equals("string") || anyText.contains(type)
                || type.isEnum() || ExtensionId.class.isAssignableFrom(type)
                || QueryParameterFilter.READERS.containsKey(type));
        assertEquals(Set.of(), unknown);
    }
}
