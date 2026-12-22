package net.exoego.keycloak.fuhito.domain;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UnitCategoriesTest {

    @Test
    void aTextNamesTheCategoriesWithACommaBetweenThem() {
        assertEquals(UnitCategories.keepOnly(UnitCategory.LATERAL_UNIT),
                UnitCategories.ofField("unitCategory", "LATERAL_UNIT"));
        assertEquals(UnitCategories.keepOnly(UnitCategory.ORDINARY_UNIT, UnitCategory.ROLLUP_UNIT),
                new UnitCategories("ROLLUP_UNIT,ORDINARY_UNIT"));
        assertEquals(Set.of(UnitCategory.ORDINARY_UNIT, UnitCategory.LEGAL_ENTITY, UnitCategory.ROLLUP_UNIT),
                UnitCategories.allExcept(UnitCategory.LATERAL_UNIT).kept());
    }

    @Test
    void aTextWithAnotherNameOrANameTwiceFails() {
        Map<String, String> wrong = Map.of("lateral", "lateral", "LATERAL_UNIT,", "", "LATERAL_UNIT, ROLLUP_UNIT",
                " ROLLUP_UNIT", ",", "");
        for (Map.Entry<String, String> bad : wrong.entrySet()) {
            FuhitoException refused = assertThrows(FuhitoException.class,
                    () -> UnitCategories.ofField("unitCategory", bad.getKey()));
            assertEquals("invalid.choice", refused.errorCode(), bad.getKey());
            assertEquals(Map.of("field", "unitCategory", "value", bad.getValue()), refused.messageParams());
        }
        FuhitoException twice = assertThrows(FuhitoException.class,
                () -> UnitCategories.ofField("unitCategory", "LATERAL_UNIT,ROLLUP_UNIT,LATERAL_UNIT"));
        assertEquals("invalid.choice_twice", twice.errorCode());
        assertEquals(Map.of("field", "unitCategory", "value", "LATERAL_UNIT"), twice.messageParams());
    }

    @Test
    void aSearchKeepsOneCategoryAtLeast() {
        assertThrows(IllegalArgumentException.class, () -> new UnitCategories(Set.of()));
    }
}
