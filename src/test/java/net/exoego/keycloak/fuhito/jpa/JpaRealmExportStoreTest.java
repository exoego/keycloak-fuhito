package net.exoego.keycloak.fuhito.jpa;

import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.RealmId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JpaRealmExportStoreTest {

    private final JpaRealmExportStore store = new JpaRealmExportStore(null, new RealmId("realm"));

    @Test
    void theLengthOfATextComesFromItsColumn() {
        assertEquals(Map.of("id", 36, "realmId", 36, "code", 64, "name", 255), store.fieldLengths("hierarchies"));
        assertEquals(36, store.fieldLengths("erasures").get("personId"));
    }

    @Test
    void aFieldOfAnExportHasTheLengthOfItsColumnAlsoUnderAnotherName() {
        assertEquals(36, store.fieldLengths("assignments").get("rowId"));
        assertEquals(36, store.fieldLengths("assignments").get("assignmentId"));
        assertEquals(36, store.fieldLengths("ref-item-names").get("id"));
        assertEquals(36, store.fieldLengths("person-names").get("id"));
        assertEquals(32, store.fieldLengths("external-ids").get("resourceType"));
    }

    @Test
    void aFieldThatTheEntityDoesNotHaveIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> store.anyTaken("people", "id from PersonEntity x where 1 = 1 or x.id", List.of("a")));
    }

    @Test
    void aListThatHasNoTableHasNoTakenId() {
        assertFalse(store.anyTaken("no-such-list", "id", List.of("a")));
    }

    @Test
    void aClobTakesAnyLength() {
        assertFalse(store.fieldLengths("change-orders").containsKey("note"));
        assertEquals(255, store.fieldLengths("change-orders").get("title"));
    }
}
