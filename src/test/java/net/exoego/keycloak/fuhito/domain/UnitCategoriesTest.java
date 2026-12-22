package net.exoego.keycloak.fuhito.domain;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UnitCategoriesTest {

    @Test
    void aTextNamesTheCategoriesWithACommaBetweenThem() {
        assertEquals(UnitCategories.keepOnly(UnitCategory.LATERAL), UnitCategories.ofField("category", "LATERAL"));
        assertEquals(UnitCategories.keepOnly(UnitCategory.ORDINARY, UnitCategory.ROLLUP),
                new UnitCategories("ROLLUP,ORDINARY"));
        assertEquals(Set.of(UnitCategory.ORDINARY, UnitCategory.LEGAL_ENTITY, UnitCategory.ROLLUP),
                UnitCategories.allExcept(UnitCategory.LATERAL).kept());
    }

    @Test
    void aTextWithAnotherNameOrANameTwiceFails() {
        for (Map.Entry<String, String> bad : Map.of("lateral", "lateral", "LATERAL,", "", "LATERAL, ROLLUP",
                " ROLLUP", ",", "").entrySet()) {
            FuhitoException refused = assertThrows(FuhitoException.class,
                    () -> UnitCategories.ofField("category", bad.getKey()));
            assertEquals("invalid.choice", refused.errorCode(), bad.getKey());
            assertEquals(Map.of("field", "category", "value", bad.getValue()), refused.messageParams());
        }
        FuhitoException twice = assertThrows(FuhitoException.class,
                () -> UnitCategories.ofField("category", "LATERAL,ROLLUP,LATERAL"));
        assertEquals("invalid.choice_twice", twice.errorCode());
        assertEquals(Map.of("field", "category", "value", "LATERAL"), twice.messageParams());
    }

    @Test
    void aSearchKeepsOneCategoryAtLeast() {
        assertThrows(IllegalArgumentException.class, () -> new UnitCategories(Set.of()));
    }
}
