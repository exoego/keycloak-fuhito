package net.exoego.keycloak.fuhito.jpa;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class OrgUnitVersionNameEntityTest {

    private static OrgUnitVersionNameEntity.Key keyOf(String versionId, String language) {
        OrgUnitVersionNameEntity.Key key = new OrgUnitVersionNameEntity.Key();
        key.versionId = versionId;
        key.language = language;
        return key;
    }

    @Test
    void aKeyIsTheVersionAndTheLanguage() {
        assertEquals(keyOf("v1", "ja"), keyOf("v1", "ja"));
        assertEquals(keyOf("v1", "ja").hashCode(), keyOf("v1", "ja").hashCode());
        assertNotEquals(keyOf("v1", "ja"), keyOf("v1", "en"));
        assertNotEquals(keyOf("v1", "ja"), keyOf("v2", "ja"));
        assertNotEquals(keyOf("v1", "ja"), (Object) "v1");
    }
}
