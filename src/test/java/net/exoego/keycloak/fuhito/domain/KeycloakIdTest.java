package net.exoego.keycloak.fuhito.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KeycloakIdTest {

    // A user of a user storage has an ID in this form.
    private static final String ID = "f:ldap:alice";

    private static final List<Function<String, KeycloakId>> TYPES =
            List.of(OrganizationId::new, RealmId::new, UserId::new);

    @Test
    void everyTypeOfIdTakesAnyTextThatKeycloakGave() throws Exception {
        Set<Class<?>> types = new HashSet<>();
        for (Function<String, KeycloakId> type : TYPES) {
            KeycloakId id = type.apply(ID);
            types.add(id.getClass());
            assertEquals(ID, id.value());
            assertEquals(ID, id.toString());
            assertEquals("fuhito/" + ID, "fuhito/" + id);
            assertEquals('"' + ID + '"', new ObjectMapper().writeValueAsString(id));
            assertEquals(id, new ObjectMapper().readValue('"' + ID + '"', id.getClass()));
            assertThrows(NullPointerException.class, () -> type.apply(null), id.getClass().getSimpleName());
        }
        assertEquals(Set.of(KeycloakId.class.getPermittedSubclasses()), types);
    }

    @Test
    void anIdThatMayBeMissingIsNullForNoText() {
        assertNull(KeycloakId.ofText(null, OrganizationId::new));
        assertNull(KeycloakId.textOf(null));
        assertEquals(new OrganizationId(ID), KeycloakId.ofText(ID, OrganizationId::new));
        assertEquals(ID, KeycloakId.textOf(new OrganizationId(ID)));
    }
}
