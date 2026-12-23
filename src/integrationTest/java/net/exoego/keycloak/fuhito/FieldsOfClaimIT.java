package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.ExampleTokens.FIELDS;
import static net.exoego.keycloak.fuhito.ExampleTokens.MOST_FIELDS;
import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldsOfClaimIT {

    private static final String MAPPER = "fuhito-assignments-mapper";
    private static final String NO_ORG_UNIT_ID = "The fields of the claim must have orgUnitId.";

    private static TestRealm realm;
    private static String user;

    @BeforeAll
    static void assignUser() throws Exception {
        realm = TestRealm.newRealm("fields-of-claim");
        String corporation = realm.legalEntity("青葉会");
        realm.refItem("JOB_TITLE", "head-nurse", "看護師長");
        user = realm.createUser("nurse");
        String periodOfService = createdId(realm.api.postJson("/periods-of-service", "{\"userId\": \"" + user
                + "\", \"validFrom\": \"2020-04-01\", \"staffNumber\": \"S-1\"}"));
        createdId(realm.api.postJson("/assignments", "{\"periodOfServiceId\": \"" + periodOfService
                + "\", \"orgUnitId\": \"" + corporation + "\", \"jobTitle\": \"head-nurse\", "
                + "\"validFrom\": \"2020-04-01\"}"));
    }

    private static String createdId(HttpResponse<String> response) throws Exception {
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private static JsonNode tokenWith(Map<String, String> settings) throws Exception {
        return ExampleTokens.ofMapper(realm.name, MAPPER, settings).accessToken(user);
    }

    private static Set<String> keysWith(String fields) throws Exception {
        Set<String> keys = new HashSet<>();
        tokenWith(Map.of(FIELDS, fields)).get("assignments").get(0).fieldNames().forEachRemaining(keys::add);
        return keys;
    }

    @Test
    void anEntryHasOnlyTheListedFields() throws Exception {
        assertEquals(Set.of("orgUnitId"), keysWith("orgUnitId"));
        assertEquals(Set.of("orgUnitId", "jobTitle", "staffNumber"), keysWith("jobTitle##staffNumber##orgUnitId"));
        // The assignment has no occupation.
        assertEquals(Set.of("orgUnitId", "status"), keysWith("orgUnitId##status##occupation"));
    }

    @Test
    void aMapperMustListKnownFieldsWithTheIdOfTheOrgUnit() throws Exception {
        assertEquals("", ExampleTokens.errorOfNewMapper(realm.name, MAPPER, Map.of(FIELDS, "orgUnitId")));
        for (Map<String, String> settings : List.of(Map.<String, String>of(), Map.of(FIELDS, ""),
                Map.of(FIELDS, "orgUnitName##jobTitle"))) {
            assertEquals(NO_ORG_UNIT_ID, ExampleTokens.errorOfNewMapper(realm.name, MAPPER, settings));
        }
        for (String unknown : List.of("salary", "OrgUnitName", "")) {
            assertEquals("The claim has no field \"" + unknown + "\". Its fields are "
                    + (MOST_FIELDS + "##staffNumber##status").replace("##", ", ") + ".",
                    ExampleTokens.errorOfNewMapper(realm.name, MAPPER, Map.of(FIELDS, "orgUnitId##" + unknown)));
        }
    }

    // Keycloak does not check the mappers of a client that it creates as a whole.
    @Test
    void aMapperThatWasNotCheckedAddsNoClaim() throws Exception {
        assertFalse(tokenWith(Map.of()).has("assignments"));
        assertFalse(tokenWith(Map.of(FIELDS, "orgUnitName")).has("assignments"));
        assertFalse(tokenWith(Map.of(FIELDS, "orgUnitId##salary")).has("assignments"));
        assertTrue(KEYCLOAK.getLogs().contains(NO_ORG_UNIT_ID));
    }

    @Test
    void theAdminConsoleOffersEveryField() {
        var fields = KEYCLOAK.getKeycloakAdminClient().serverInfo().getInfo().getProtocolMapperTypes()
                .get("openid-connect").stream()
                .filter(type -> type.getId().equals(MAPPER))
                .flatMap(type -> type.getProperties().stream())
                .filter(property -> property.getName().equals(FIELDS))
                .findFirst()
                .orElseThrow();

        assertEquals("MultivaluedList", fields.getType());
        assertTrue(fields.isRequired());
        assertEquals(List.of((MOST_FIELDS + "##staffNumber##status").split("##")), fields.getOptions());
    }
}
