package net.exoego.keycloak.fuhito.keycloak;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.rest.RestoreOnly;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyRoleFilterTest {

    private static final Map<String, Method> ENDPOINTS = QueryParameterFilterTest.resourceEndpoints();

    private static Set<String> endpointVerbs(boolean body) {
        return ENDPOINTS.entrySet().stream()
                .filter(endpoint -> BodyRoleFilter.readsBody(endpoint.getValue()) == body)
                .map(endpoint -> endpoint.getKey().substring(0, endpoint.getKey().indexOf(' ')))
                .collect(Collectors.toSet());
    }

    @Test
    void aMethodReadsABodyForAParameterThatJaxRsBindsToNothingElse() {
        assertTrue(BodyRoleFilter.readsBody(ENDPOINTS.get("POST /imports")));
        assertTrue(BodyRoleFilter.readsBody(ENDPOINTS.get("POST /imports/csv/{list}")));
        assertTrue(BodyRoleFilter.readsBody(ENDPOINTS.get("POST /restore")));
        assertTrue(BodyRoleFilter.readsBody(ENDPOINTS.get("PUT /people/{id}")));
        assertFalse(BodyRoleFilter.readsBody(ENDPOINTS.get("GET /people")));
        assertFalse(BodyRoleFilter.readsBody(ENDPOINTS.get("GET /people/{id}")));
        assertFalse(BodyRoleFilter.readsBody(ENDPOINTS.get("DELETE /people/{id}")));
    }

    // The filter asks for the role of a write, or of a restore. A read or an erase with a body would need another.
    @Test
    void onlyAPostOrAPutReadsABody() {
        assertEquals(Set.of("POST", "PUT"), endpointVerbs(true));
    }

    @Test
    void onlyTheRestoreNeedsTheRoleOfARestore() {
        assertEquals(List.of("POST /restore"), ENDPOINTS.entrySet().stream()
                .filter(endpoint -> endpoint.getValue().isAnnotationPresent(RestoreOnly.class))
                .map(Map.Entry::getKey)
                .toList());
    }
}
