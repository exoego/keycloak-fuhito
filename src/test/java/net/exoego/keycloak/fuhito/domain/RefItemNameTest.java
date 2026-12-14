package net.exoego.keycloak.fuhito.domain;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RefItemNameTest {

    @Test
    void checksTheNamesOfARequest() {
        assertEquals(new Localized<>("ja", Map.of("ja", new RefItemName("部長"), "en-us", new RefItemName("Manager"))),
                RefItemName.checkedNames("ja",
                        Map.of("ja", new RefItemName("部長"), "en-us", new RefItemName("Manager"))));
    }

    @Test
    void rejectsBadNames() {
        assertEquals("invalid.required", failureCode(null, Map.of("ja", new RefItemName("部長"))));
        assertEquals("invalid.primary_language", failureCode("ja", Map.of("en", new RefItemName("Manager"))));
        FuhitoException blank = assertThrows(FuhitoException.class,
                () -> RefItemName.checkedNames("ja", Map.of("ja", new RefItemName(" "))));
        assertEquals("invalid.name", blank.errorCode());
        assertEquals(Map.of("field", "names.ja.name"), blank.messageParams());
        FuhitoException padded = assertThrows(FuhitoException.class,
                () -> RefItemName.checkedNames("ja", Map.of("ja", new RefItemName("部長\t"))));
        assertEquals("invalid.surrounding_space", padded.errorCode());
        assertEquals(Map.of("field", "names.ja.name"), padded.messageParams());
    }

    private static String failureCode(String primaryLanguage, Map<String, RefItemName> names) {
        return assertThrows(FuhitoException.class, () -> RefItemName.checkedNames(primaryLanguage, names)).errorCode();
    }
}
