package net.exoego.keycloak.fuhito.jpa;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class RefKindNameEntityTest {

    private static RefKindNameEntity.Key keyOf(String kindId, String language) {
        RefKindNameEntity.Key key = new RefKindNameEntity.Key();
        key.kindId = kindId;
        key.language = language;
        return key;
    }

    @Test
    void aKeyIsTheKindAndTheLanguage() {
        assertEquals(keyOf("k1", "ja"), keyOf("k1", "ja"));
        assertEquals(keyOf("k1", "ja").hashCode(), keyOf("k1", "ja").hashCode());
        assertNotEquals(keyOf("k1", "ja"), keyOf("k1", "en"));
        assertNotEquals(keyOf("k1", "ja"), keyOf("k2", "ja"));
        assertNotEquals(keyOf("k1", "ja"), (Object) "k1");
    }
}
