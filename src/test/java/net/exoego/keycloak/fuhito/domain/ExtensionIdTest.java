package net.exoego.keycloak.fuhito.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExtensionIdTest {

    private static final String ID = "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e";

    @Test
    void anIdIsTheTextOfAUuidInLowerCase() {
        for (int i = 0; i < 100; i++) {
            String random = UUID.randomUUID().toString();
            assertTrue(ExtensionId.hasForm(random), random);
        }
        assertTrue(ExtensionId.hasForm("00000000-0000-0000-0000-000000000000"));
        assertTrue(ExtensionId.hasForm("ffffffff-ffff-ffff-ffff-ffffffffffff"));
        for (String bad : List.of("", "x", ID.toUpperCase(Locale.ROOT), "9B2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e",
                "{" + ID + "}", ID.replace("-", ""), " " + ID, ID + " ", "1-2-3-4-5", ID.substring(1), ID + "0",
                ID.replace('-', '_'), ID.replace('e', 'g'), "９" + ID.substring(1),
                "9b2f4e0a-6c1d4-f3b-8a7e-5d2c1b0a9f8e",
                "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8/")) {
            assertFalse(ExtensionId.hasForm(bad), bad);
            assertThrows(IllegalArgumentException.class, () -> new OrgUnitId(bad), bad);
        }
    }

    // Each type of ID takes the same form and gives back its text.
    private static final List<Function<String, ExtensionId>> TYPES = List.of(AnyResourceId::new, AssignmentId::new,
            AssignmentRowId::new, AttributeDefinitionId::new, ChangeOrderId::new, EmploymentId::new,
            PeriodOfServiceTermsId::new, ExternalIdRowId::new, HierarchyId::new, OrgUnitId::new, OrgUnitLinkId::new,
            OrgUnitSuccessionId::new, OrgUnitVersionId::new, PeriodOfServiceId::new, PersonId::new,
            PersonNamePeriodId::new, QualificationId::new, RefItemId::new, RefItemPeriodId::new, RefKindId::new,
            ReportingLineId::new, UnitRoleId::new);

    @Test
    void everyTypeOfIdTakesOnlyTheTextOfAUuidInLowerCase() throws Exception {
        Set<Class<?>> types = new HashSet<>();
        for (Function<String, ExtensionId> type : TYPES) {
            ExtensionId id = type.apply(ID);
            types.add(id.getClass());
            assertEquals(ID, id.value());
            assertEquals(ID, id.toString());
            assertEquals('"' + ID + '"', new ObjectMapper().writeValueAsString(id));
            assertEquals(id, new ObjectMapper().readValue('"' + ID + '"', id.getClass()));
            assertThrows(IllegalArgumentException.class, () -> type.apply(ID.toUpperCase(Locale.ROOT)),
                    id.getClass().getSimpleName());
        }
        assertEquals(recordsOf(ExtensionId.class), types);
    }

    private static Set<Class<?>> recordsOf(Class<?> type) {
        if (!type.isInterface()) {
            return Set.of(type);
        }
        Set<Class<?>> records = new HashSet<>();
        for (Class<?> permitted : type.getPermittedSubclasses()) {
            records.addAll(recordsOf(permitted));
        }
        return records;
    }

    // A path, a message, and the change log join an ID as its text.
    @Test
    void anIdIsWrittenAsItsText() throws Exception {
        OrgUnitId id = new OrgUnitId(ID);

        assertEquals(ID, id.toString());
        assertEquals("fuhito/org-units/" + ID, "fuhito/org-units/" + id);
        assertEquals('"' + ID + '"', new ObjectMapper().writeValueAsString(id));
        assertEquals(id, new ObjectMapper().readValue('"' + ID + '"', OrgUnitId.class));
    }

    @Test
    void anIdThatMayBeMissingIsNullForNoText() {
        assertNull(ExtensionId.ofText(null, PersonId::new));
        assertNull(ExtensionId.textOf(null));
        assertEquals(new PersonId(ID), ExtensionId.ofText(ID, PersonId::new));
        assertEquals(ID, ExtensionId.textOf(new PersonId(ID)));
    }

    @Test
    void aNewIdIsARandomUuid() {
        RefItemId first = ExtensionId.randomId(RefItemId::new);
        RefItemId second = ExtensionId.randomId(RefItemId::new);

        assertTrue(ExtensionId.hasForm(first.value()), first.value());
        assertNotEquals(first, second);
    }
}
