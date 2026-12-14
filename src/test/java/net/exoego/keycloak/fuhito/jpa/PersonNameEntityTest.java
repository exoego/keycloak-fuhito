package net.exoego.keycloak.fuhito.jpa;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PersonNameEntityTest {

    private static PersonNameEntity.Key keyOf(String personId, String language) {
        PersonNameEntity.Key key = new PersonNameEntity.Key();
        key.personId = personId;
        key.language = language;
        return key;
    }

    @Test
    void aKeyIsThePersonAndTheLanguage() {
        assertEquals(keyOf("p1", "ja"), keyOf("p1", "ja"));
        assertEquals(keyOf("p1", "ja").hashCode(), keyOf("p1", "ja").hashCode());
        assertNotEquals(keyOf("p1", "ja"), keyOf("p1", "en"));
        assertNotEquals(keyOf("p1", "ja"), keyOf("p2", "ja"));
        assertNotEquals(keyOf("p1", "ja"), (Object) "p1");
    }
}
