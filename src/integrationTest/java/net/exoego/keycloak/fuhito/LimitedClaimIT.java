package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimitedClaimIT {

    private static final String MAPPER = "fuhito-assignments-mapper";
    private static final String LIMIT = "fuhito.limit.orgUnitIds";

    private static TestRealm realm;
    private static String corporation;
    private static String hospital;
    private static String nursing;
    private static String clinic;
    private static String user;

    @BeforeAll
    static void assignUserToEachUnit() throws Exception {
        realm = TestRealm.newRealm("limited-claim");
        corporation = realm.legalEntity("青葉会");
        hospital = createUnit("中央病院", corporation);
        nursing = createUnit("看護部", hospital);
        clinic = createUnit("分院", corporation);
        user = realm.createUser("nurse");
        String periodOfService = createdId(realm.api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2020-04-01\"}"));
        for (String unit : List.of(corporation, hospital, nursing, clinic)) {
            createdId(realm.api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                    + "\", \"orgUnitId\": \"" + unit + "\", \"validFrom\": \"2020-04-01\"}"));
        }
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static String createUnit(String name, String parentId) throws Exception {
        return createdId(realm.api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": "
                + "{\"name\": \"" + name + "\"}}, \"validFrom\": \"2020-04-01\", \"parentId\": \"" + parentId + "\"}"));
    }

    private static List<String> namesIn(JsonNode units, String field) {
        List<String> names = new ArrayList<>();
        units.forEach(unit -> names.add(unit.get(field).asText()));
        return names.stream().sorted().toList();
    }

    private static Map<String, String> limitedTo(String limit) {
        return Map.of(LIMIT, limit, ExampleTokens.FIELDS, "orgUnitId##orgUnitName##orgUnitPath");
    }

    private static List<String> unitsInToken(String limit) throws Exception {
        JsonNode token = ExampleTokens.ofMapper(realm.name, MAPPER, limitedTo(limit)).accessToken(user);
        return namesIn(token.get("assignments"), "orgUnitName");
    }

    private static String errorOfNewMapper(Map<String, String> settings) throws Exception {
        return ExampleTokens.errorOfNewMapper(realm.name, MAPPER, settings);
    }

    @Test
    void onlyTheNamedUnitsAndTheUnitsBelowThemAreAdded() throws Exception {
        assertEquals(List.of("中央病院", "看護部"), unitsInToken(hospital));
        assertEquals(List.of("分院", "看護部"), unitsInToken(nursing + "##" + clinic));
        assertEquals(List.of("中央病院", "分院", "看護部", "青葉会"), unitsInToken(corporation));
        assertEquals(List.of("中央病院", "分院", "看護部", "青葉会"), unitsInToken(""));
    }

    @Test
    void thePathStillStartsAtTheRoot() throws Exception {
        JsonNode token = ExampleTokens.ofMapper(realm.name, MAPPER, limitedTo(nursing)).accessToken(user);

        List<String> path = new ArrayList<>();
        token.get("assignments").get(0).get("orgUnitPath").forEach(unit -> path.add(unit.get("name").asText()));
        assertEquals(List.of("青葉会", "中央病院", "看護部"), path);
    }

    @Test
    void aNamedUnitThatDoesNotExistAddsNothing() throws Exception {
        String missing = UUID.randomUUID().toString();

        assertEquals(List.of(), unitsInToken(missing));
        assertEquals(List.of("分院"), unitsInToken(missing + "##" + clinic));
        assertTrue(KEYCLOAK.getLogs().contains("is limited to org units that do not exist. Their IDs are " + missing
                + "."));
    }

    // Keycloak does not check the mappers of a client that it creates as a whole.
    @Test
    void aLimitThatCannotBeReadGivesNoClaim() throws Exception {
        for (String bad : List.of("##", clinic + "##", "中央病院")) {
            JsonNode token = ExampleTokens.ofMapper(realm.name, MAPPER, limitedTo(bad)).accessToken(user);
            assertNull(token.get("assignments"), bad);
        }
    }

    @Test
    void aMapperTakesOnlyIdsOfOrgUnitsOfTheRealm() throws Exception {
        assertEquals("", errorOfNewMapper(Map.of(ExampleTokens.FIELDS, "orgUnitId")));
        assertEquals("", errorOfNewMapper(limitedTo(hospital + "##" + clinic)));
        assertEquals("", errorOfNewMapper(limitedTo("")));
        String missing = UUID.randomUUID().toString();
        assertEquals("The realm has no org unit with the ID " + missing + ".", errorOfNewMapper(limitedTo(missing)));
        assertEquals("Each org unit of the limit must be the ID of an org unit.",
                errorOfNewMapper(limitedTo(hospital + "##")));
        assertEquals("Each org unit of the limit must be the ID of an org unit.",
                errorOfNewMapper(limitedTo("中央病院")));
    }
}
