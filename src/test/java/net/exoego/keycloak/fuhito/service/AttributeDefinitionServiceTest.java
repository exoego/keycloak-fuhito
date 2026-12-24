package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.service.ImportReport.Write;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.TestIds.itemId;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttributeDefinitionServiceTest {

    private final MemoryAttributeDefinitionStore store = new MemoryAttributeDefinitionStore();
    private final MemoryRefItemStore refItems = new MemoryRefItemStore();
    private final MemoryAttributeValueStore values = new MemoryAttributeValueStore();
    private final AttributeDefinitionService service = FixedKindDefinitions.newService(store, values, refItems);

    private static String errorCodeOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    @Test
    void definesChecksAndChangesAttributes() {
        refItems.insertItem(RefItem
                .ofKind(itemId("site-1"), RefKind.OCCUPATION, TestIds.anyRefItemCode("nurse"),
                        ItemNames.localizedEnglish("Nurse")));
        AttributeDefinition shift = service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "shift",
                AttributeDefinition.Type.STRING, null, null, true, null)
                .definition();
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "beds", AttributeDefinition.Type.NUMBER, null,
                null, null, null);
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "night", AttributeDefinition.Type.BOOLEAN, null,
                null, null, null);
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "since", AttributeDefinition.Type.DATE, null,
                null, null, null);
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "also", AttributeDefinition.Type.REF_ITEM,
                TestIds.refKindCode("OCCUPATION"), null, null, null);
        service.createDefinition(AttributeDefinition.Target.PERSON, "shift", AttributeDefinition.Type.NUMBER, null,
                null, null, null);

        assertTrue(shift.required());
        assertEquals(List.of("also", "beds", "night", "shift", "since"),
                service.listDefinitions(AttributeDefinition.Target.ASSIGNMENT).stream()
                .map(AttributeDefinition::name).toList());
        Map<String, Object> good = Map.of("shift", "early", "beds", 3, "night", true, "since", "2026-04-01",
                "also", "nurse");
        assertEquals(good, service.checkAttributes(Target.ASSIGNMENT, good));
        assertEquals("attribute.required",
                errorCodeOf(() -> service.checkAttributes(Target.ASSIGNMENT, Map.of("beds", 1))));
        Map<String, Object> missing = new HashMap<>(Map.of("beds", 1));
        missing.put("shift", null);
        assertEquals("attribute.required", errorCodeOf(() -> service.checkAttributes(Target.ASSIGNMENT, missing)));
        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("shift", 1), Map.of("shift", "a", "beds", "3"),
                Map.of("shift", "a", "night", "yes"), Map.of("shift", "a", "since", "April"),
                Map.of("shift", "a", "since", "0000-12-31"), Map.of("shift", "a", "since", "+10000-01-01"),
                Map.of("shift", "a", "also", "clerk"), Map.of("shift", "a", "beds", new BigDecimal("1e400")),
                Map.of("shift", "a", "beds", new BigDecimal("50.000000000000001")),
                Map.of("shift", "a", "beds", 9007199254740993L), Map.of("shift", "a", "beds", Double.NaN))) {
            assertEquals("attribute.bad_value", errorCodeOf(() -> service.checkAttributes(Target.ASSIGNMENT, bad)),
                    bad.toString());
        }
        assertEquals(Map.of("shift", new BigDecimal("1.5")), service.checkAttributes(Target.PERSON,
                Map.of("shift", new BigDecimal("1.5"))));
        assertEquals("attribute.unknown", errorCodeOf(() -> service.checkAttributes(Target.ASSIGNMENT,
                Map.of("shift", "early", "free", 1))));
        assertEquals("attribute.unknown",
                errorCodeOf(() -> service.checkAttributes(Target.ORG_UNIT, Map.of("shift", "early"))));
        assertEquals(Map.of(), service.checkAttributes(Target.ORG_UNIT, null));

        assertEquals("invalid.value_fixed",
                errorCodeOf(() -> service.replaceDefinition(shift.id(), AttributeDefinition.Type.NUMBER, null, null,
                false, null)));
        service.replaceDefinition(shift.id(), AttributeDefinition.Type.STRING, null, false, false, null);
        assertEquals(Map.of("beds", 1), service.checkAttributes(Target.ASSIGNMENT, Map.of("beds", 1)));
        service.deleteDefinition(shift.id(), false);
        assertEquals("attribute.not_found", errorCodeOf(() -> service.getDefinition(shift.id())));
    }

    @Test
    void checksEachElementOfAList() {
        refItems.insertItem(RefItem
                .ofKind(itemId("site-1"), RefKind.OCCUPATION, TestIds.anyRefItemCode("nurse"),
                        ItemNames.localizedEnglish("Nurse")));
        refItems.insertItem(RefItem
                .ofKind(itemId("site-2"), RefKind.OCCUPATION, TestIds.anyRefItemCode("clerk"),
                        ItemNames.localizedEnglish("Clerk"))
                .withDisplayOrder(1));
        AttributeDefinition sites = service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "sites",
                AttributeDefinition.Type.REF_ITEM, TestIds.refKindCode("OCCUPATION"), true, true, null)
                .definition();
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "days", AttributeDefinition.Type.NUMBER, null,
                true, null, null);
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "note", AttributeDefinition.Type.STRING, null,
                false, null, null);

        assertTrue(sites.multiple());
        Map<String, Object> good = Map.of("sites", List.of("nurse", "clerk"), "days", List.of(1, 3, 5));
        assertEquals(good, service.checkAttributes(Target.ASSIGNMENT, good));
        FuhitoException noSites = assertThrows(FuhitoException.class,
                () -> service.checkAttributes(Target.ASSIGNMENT, Map.of("sites", List.of())));
        assertEquals("invalid.blank", noSites.errorCode());
        assertEquals(Map.of("field", "attributes.sites"), noSites.messageParams());
        assertEquals(Map.of("field", "attributes.days"), assertThrows(FuhitoException.class,
                () -> service.checkAttributes(Target.ASSIGNMENT,
                        Map.of("sites", List.of("nurse"), "days", List.of()))).messageParams());
        assertEquals("attribute.required",
                errorCodeOf(() -> service.checkAttributes(Target.ASSIGNMENT, Map.of("days", List.of(1)))));
        List<Object> withNull = new ArrayList<>(List.of("nurse"));
        withNull.add(null);
        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("sites", "nurse"),
                Map.of("sites", List.of("nurse", "driver")), Map.of("sites", withNull),
                Map.of("sites", List.of("nurse"), "days", List.of("1")),
                Map.of("sites", List.of("nurse"), "days", List.of(1, new BigDecimal("1e-400"))),
                Map.of("sites", List.of("nurse"), "note", List.of("a")))) {
            assertEquals("attribute.bad_value", errorCodeOf(() -> service.checkAttributes(Target.ASSIGNMENT, bad)),
                    bad.toString());
        }
        assertEquals(Map.of("name", "sites", "type", "REF_ITEM[] OCCUPATION"), assertThrows(FuhitoException.class,
                () -> service.checkAttributes(Target.ASSIGNMENT, Map.of("sites", "nurse"))).messageParams());
        assertEquals(Map.of("name", "days", "type", "NUMBER[]"), assertThrows(FuhitoException.class,
                () -> service.checkAttributes(Target.ASSIGNMENT, Map.of("sites", List.of("nurse"), "days", 1)))
                        .messageParams());

        assertEquals(Map.of("field", "multiple"), assertThrows(FuhitoException.class,
                () -> service.replaceDefinition(sites.id(), AttributeDefinition.Type.REF_ITEM,
                TestIds.refKindCode("OCCUPATION"), false,
                true, null))
                        .messageParams());
        assertTrue(service.getDefinition(sites.id()).multiple());
    }

    @Test
    void anAttributeRejectsAnEmptyText() {
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "shifts", AttributeDefinition.Type.STRING, null,
                true, null, null);
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "note", AttributeDefinition.Type.STRING, null,
                false, null, null);
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "since", AttributeDefinition.Type.DATE, null,
                false, null, null);

        Map<String, Object> good = Map.of("shifts", List.of("night", "day off"), "note", "a\nb");
        assertEquals(good, service.checkAttributes(Target.ASSIGNMENT, good));
        for (List<String> bad : List.of(List.of("night", ""), List.of(" "), List.of("\t", "day"))) {
            FuhitoException e = assertThrows(FuhitoException.class,
                    () -> service.checkAttributes(Target.ASSIGNMENT, Map.of("shifts", bad)));
            assertEquals("invalid.blank", e.errorCode(), bad.toString());
            assertEquals(Map.of("field", "attributes.shifts"), e.messageParams());
        }
        for (String bad : List.of("", " ", "\u3000")) {
            assertEquals(Map.of("field", "attributes.note"), assertThrows(FuhitoException.class,
                    () -> service.checkAttributes(Target.ASSIGNMENT, Map.of("note", bad))).messageParams());
        }
        assertEquals("invalid.blank",
                errorCodeOf(() -> service.checkAttributes(Target.ASSIGNMENT, Map.of("since", ""))));
    }

    @Test
    void aTextOfTheTypeStringHasNoSpacesAroundIt() {
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "shifts", AttributeDefinition.Type.STRING, null,
                true, null, null);
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "note", AttributeDefinition.Type.STRING, null,
                false, null, null);
        service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "since", AttributeDefinition.Type.DATE, null,
                false, null, null);

        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("note", " a"), Map.of("note", "a　"),
                Map.of("note", "line 1\nline 2\n"), Map.of("shifts", List.of("night", "day\t")))) {
            FuhitoException e = assertThrows(FuhitoException.class,
                    () -> service.checkAttributes(Target.ASSIGNMENT, bad));
            assertEquals("invalid.surrounding_space", e.errorCode(), bad.toString());
            assertEquals(Map.of("field", "attributes." + bad.keySet().iterator().next()), e.messageParams());
        }
        assertEquals("attribute.bad_value", errorCodeOf(() -> service.checkAttributes(Target.ASSIGNMENT, Map.of("since",
                " 2026-04-01"))));
    }

    @Test
    void rejectsABadDefinition() {
        service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "beds", AttributeDefinition.Type.NUMBER, null,
                null, null, null);

        assertEquals("attribute.name_taken",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "beds",
                AttributeDefinition.Type.STRING, null, null, null, null)));
        assertEquals("attribute.bad_name",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.ORG_UNIT, " beds",
                AttributeDefinition.Type.STRING, null, null, null, null)));
        assertEquals("invalid.hidden_character",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "be\nds",
                AttributeDefinition.Type.STRING, null, null, null, null)));
        assertEquals("attribute.bad_name",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "x".repeat(65),
                AttributeDefinition.Type.STRING, null, null, null, null)));
        assertEquals("attribute.ref_kind",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "kind",
                AttributeDefinition.Type.REF_ITEM, null, null, null, null)));
        assertEquals("attribute.ref_kind",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "kind",
                AttributeDefinition.Type.STRING, TestIds.refKindCode("GRADE"), null, null, null)));
        assertEquals("invalid.choice", errorCodeOf(() -> AttributeDefinition.targetOf("ROOM")));
        assertEquals("invalid.choice", errorCodeOf(() -> AttributeDefinition.typeOf("LIST")));
        assertNull(AttributeDefinition.targetOf(null));
        assertNull(AttributeDefinition.typeOf(null));
        assertEquals("invalid.required",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "x", null, null, null,
                null, null)));
        assertEquals(1, store.definitions.size());
    }

    @Test
    void aNewRequiredAttributeFillsEveryRowWithNoValue() {
        values.addRow(Target.ORG_UNIT, "u-1", Map.of());
        values.addRow(Target.ORG_UNIT, "u-1", Map.of("note", "x"));
        values.addRow(Target.ORG_UNIT, "u-2", Map.of());
        values.addRow(Target.PERSON, "p-1", Map.of());

        FuhitoException missing = assertThrows(FuhitoException.class,
                () -> service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "beds",
                AttributeDefinition.Type.NUMBER, null, null, true, null));
        assertEquals("attribute.fill_value_required", missing.errorCode());
        assertEquals(Map.of("target", "ORG_UNIT", "name", "beds", "count", "3"), missing.messageParams());
        assertEquals(List.of(), store.definitions);

        AttributeDefinitionService.Written written = service.createDefinition(AttributeDefinition.Target.ORG_UNIT,
                "beds", AttributeDefinition.Type.NUMBER, null, null, true, 30);
        assertTrue(written.definition().required());
        assertEquals(List.of(new AttributeValueWrite(Target.ORG_UNIT, "u-1"),
                new AttributeValueWrite(Target.ORG_UNIT, "u-2")), written.values());
        assertEquals(List.of(Map.of("beds", 30), Map.of("note", "x", "beds", 30), Map.of("beds", 30), Map.of()),
                values.rows.stream().map(MemoryAttributeValueStore.Row::attributes).toList());
        // Each resource counts up once, however many of its versions got the value.
        assertEquals(Map.of("u-1", 2L, "u-2", 2L, "p-1", 1L), values.versions);
    }

    @Test
    void aChangeToRequiredFillsOnlyTheRowsWithNoValue() {
        refItems.insertItem(RefItem
                .ofKind(itemId("site-1"), RefKind.OCCUPATION, TestIds.anyRefItemCode("nurse"),
                        ItemNames.localizedEnglish("Nurse")));
        AttributeDefinition sites = service.createDefinition(AttributeDefinition.Target.PERSON, "sites",
                AttributeDefinition.Type.REF_ITEM, TestIds.refKindCode("OCCUPATION"), true, null, null)
                .definition();
        values.addRow(Target.PERSON, "p-1", Map.of("sites", List.of("nurse")));
        Map<String, Object> cleared = new HashMap<>();
        cleared.put("sites", null);
        values.addRow(Target.PERSON, "p-2", cleared);
        values.addRow(Target.PERSON, "p-3", Map.of());

        assertEquals("attribute.fill_value_required", errorCodeOf(() -> service.replaceDefinition(sites.id(), null,
                null, null, true, null)));
        assertFalse(service.getDefinition(sites.id()).required());
        AttributeDefinitionService.Written written = service.replaceDefinition(sites.id(),
                AttributeDefinition.Type.REF_ITEM, TestIds.refKindCode("OCCUPATION"), true, true, List.of("nurse"));
        assertEquals(List.of("p-2", "p-3"), written.values().stream().map(Write::resourceId).toList());
        assertEquals(List.of(Map.of("sites", List.of("nurse"))), values.rows.stream()
                .map(MemoryAttributeValueStore.Row::attributes).distinct().toList());
        assertEquals(Map.of("p-1", 1L, "p-2", 2L, "p-3", 2L), values.versions);

        // A read of a required definition is a body of a write. Every row has a value, so nothing is filled.
        assertEquals(List.of(),
                service.replaceDefinition(sites.id(), AttributeDefinition.Type.REF_ITEM,
                TestIds.refKindCode("OCCUPATION"), true, true,
                null).values());
        assertEquals(List.of(),
                service.replaceDefinition(sites.id(), null, null, null, true, List.of("nurse")).values());
        assertEquals(Map.of("p-1", 1L, "p-2", 2L, "p-3", 2L), values.versions);
    }

    @Test
    void aFillWithNoRowWithoutAValueWritesNothing() {
        values.addRow(Target.PERSON, "p-1", Map.of("note", "x"));
        AttributeDefinition note = service.createDefinition(AttributeDefinition.Target.PERSON, "note",
                AttributeDefinition.Type.STRING, null, null, null, null)
                .definition();

        assertEquals(List.of(), service.replaceDefinition(note.id(), null, null, null, true, "none").values());
        assertEquals(List.of(),
                service.createDefinition(AttributeDefinition.Target.ORG_UNIT, "beds", AttributeDefinition.Type.NUMBER,
                null, null, true, 1).values());
        assertEquals(Map.of("p-1", 1L), values.versions);
    }

    @Test
    void theValueToFillMustFitTheDefinition() {
        refItems.insertItem(RefItem
                .ofKind(itemId("site-1"), RefKind.OCCUPATION, TestIds.anyRefItemCode("nurse"),
                        ItemNames.localizedEnglish("Nurse")));
        values.addRow(Target.PERSON, "p-1", Map.of());

        FuhitoException notRequired = assertThrows(FuhitoException.class,
                () -> service.createDefinition(AttributeDefinition.Target.PERSON, "beds",
                AttributeDefinition.Type.NUMBER, null, null, false, 3));
        assertEquals("invalid.not_together", notRequired.errorCode());
        assertEquals(Map.of("field", "fillValue", "otherField", "required"), notRequired.messageParams());
        assertEquals("invalid.not_together",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "beds",
                AttributeDefinition.Type.NUMBER, null, null, null, 3)));
        assertEquals("attribute.bad_value",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "beds",
                AttributeDefinition.Type.NUMBER, null, null, true, "3")));
        assertEquals("attribute.bad_value",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "beds",
                AttributeDefinition.Type.NUMBER, null, null, true, new BigDecimal("1e400"))));
        assertEquals("attribute.bad_value",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "beds",
                AttributeDefinition.Type.NUMBER, null, true, true, 3)));
        assertEquals("attribute.bad_value",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "beds",
                AttributeDefinition.Type.NUMBER, null, null, true, List.of(3))));
        assertEquals("attribute.bad_value",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "job",
                AttributeDefinition.Type.REF_ITEM, TestIds.refKindCode("OCCUPATION"), null, true, "clerk")));
        assertEquals("invalid.blank",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "jobs",
                AttributeDefinition.Type.REF_ITEM, TestIds.refKindCode("OCCUPATION"), true, true, List.of())));
        assertEquals("invalid.blank",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "note",
                AttributeDefinition.Type.STRING, null, null, true, " ")));
        FuhitoException padded = assertThrows(FuhitoException.class,
                () -> service.createDefinition(AttributeDefinition.Target.PERSON, "tags",
                AttributeDefinition.Type.STRING, null, true, true, List.of("a", " b")));
        assertEquals("invalid.surrounding_space", padded.errorCode());
        assertEquals(Map.of("field", "fillValue"), padded.messageParams());
        assertEquals("attribute.too_large",
                errorCodeOf(() -> service.createDefinition(AttributeDefinition.Target.PERSON, "note",
                AttributeDefinition.Type.STRING, null, null, true, "a".repeat(65_536))));
        assertEquals(List.of(), store.definitions);
        assertEquals(List.of(Map.of()), values.rows.stream().map(MemoryAttributeValueStore.Row::attributes).toList());

        AttributeDefinition note = service.createDefinition(AttributeDefinition.Target.PERSON, "note",
                AttributeDefinition.Type.STRING, null, null, true, "x")
                .definition();
        assertEquals("invalid.not_together",
                errorCodeOf(() -> service.replaceDefinition(note.id(), null, null, null, false, "y")));
        assertEquals(List.of("p-1"),
                service.createDefinition(AttributeDefinition.Target.PERSON, "jobs", AttributeDefinition.Type.REF_ITEM,
                TestIds.refKindCode("OCCUPATION"), true, true,
                List.of("nurse")).values().stream().map(Write::resourceId).toList());
    }

    @Test
    void aFillThatMakesARowTooLargeFails() {
        values.addRow(Target.PERSON, "p-1", Map.of("note", "a".repeat(65_500)));

        FuhitoException large = assertThrows(FuhitoException.class,
                () -> service.createDefinition(AttributeDefinition.Target.PERSON, "memo",
                AttributeDefinition.Type.STRING, null, null, true, "b".repeat(100)));
        assertEquals("attribute.too_large", large.errorCode());
        assertEquals(Map.of("size", "65621", "max", "65536"), large.messageParams());
        assertEquals(List.of(), store.definitions);
    }

    @Test
    void aDeleteFailsWhileARowHasAValueOrClearsIt() {
        AttributeDefinition note = service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "note",
                AttributeDefinition.Type.STRING, null, null, null, null)
                .definition();
        values.addRow(Target.ASSIGNMENT, "a-1", Map.of("note", "x"));
        values.addRow(Target.ASSIGNMENT, "a-1", Map.of("note", "y", "beds", 1));
        // A row with null for the name has no value.
        Map<String, Object> withNull = new HashMap<>();
        withNull.put("note", null);
        values.addRow(Target.ASSIGNMENT, "a-2", withNull);
        values.addRow(Target.ASSIGNMENT, "a-3", Map.of("beds", 2));
        values.addRow(Target.PERSON, "p-1", Map.of("note", "z"));

        FuhitoException inUse = assertThrows(FuhitoException.class, () -> service.deleteDefinition(note.id(), false));
        assertEquals("attribute.in_use", inUse.errorCode());
        assertEquals(Map.of("id", note.id().value(), "target", "ASSIGNMENT", "name", "note", "count", "2"),
                inUse.messageParams());
        assertEquals(1, store.definitions.size());

        assertEquals(List.of(new AttributeValueWrite(Target.ASSIGNMENT, "a-1")),
                service.deleteDefinition(note.id(), true));
        assertEquals(List.of(Map.of(), Map.of("beds", 1), withNull, Map.of("beds", 2), Map.of("note", "z")),
                values.rows.stream().map(MemoryAttributeValueStore.Row::attributes).toList());
        assertEquals(Map.of("a-1", 2L, "a-2", 1L, "a-3", 1L, "p-1", 1L), values.versions);
        assertEquals(List.of(), store.definitions);

        AttributeDefinition unused = service.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "note",
                AttributeDefinition.Type.STRING, null, null, null, null)
                .definition();
        // The row with null blocks no delete.
        assertEquals(List.of(), service.deleteDefinition(unused.id(), false));
        assertEquals("attribute.not_found", errorCodeOf(() -> service.deleteDefinition(unused.id(), true)));
    }

    @Test
    void rulesOfGivenDefinitionsAndItemsReadNothingOfTheRealm() {
        service.createDefinition(AttributeDefinition.Target.PERSON, "note", AttributeDefinition.Type.NUMBER, null, null,
                null, null);
        refItems.insertItem(RefItem
                .ofKind(itemId("site-1"), RefKind.OCCUPATION, TestIds.anyRefItemCode("clerk"),
                        ItemNames.localizedEnglish("Clerk")));
        AttributeRules rules = AttributeDefinitionService.ofDefinitions(List.of(
                new AttributeDefinition(idNamed("d-1", AttributeDefinitionId::new), Target.PERSON, "note",
                        AttributeDefinition.Type.STRING, null, false, false, 1),
                new AttributeDefinition(idNamed("d-2", AttributeDefinitionId::new), Target.PERSON, "jobs",
                        AttributeDefinition.Type.REF_ITEM, TestIds.refKindCode("OCCUPATION"), true, true, 1),
                new AttributeDefinition(idNamed("d-3", AttributeDefinitionId::new), Target.ASSIGNMENT, "beds",
                        AttributeDefinition.Type.NUMBER, null, false, true, 1)),
                (kind, code) -> kind.isCodeOf(RefKind.OCCUPATION) && code.value().equals("nurse"));

        Map<String, Object> good = Map.of("note", "a", "jobs", List.of("nurse"));
        assertEquals(good, rules.checkAttributes(Target.PERSON, good));
        assertEquals(Map.of("beds", 1), rules.checkAttributes(Target.ASSIGNMENT, Map.of("beds", 1)));
        assertEquals(Map.of("name", "jobs", "type", "REF_ITEM[] OCCUPATION"), assertThrows(FuhitoException.class,
                () -> rules.checkAttributes(Target.PERSON, Map.of("jobs", List.of("clerk")))).messageParams());
        assertEquals("attribute.bad_value", errorCodeOf(() -> rules.checkAttributes(Target.PERSON, Map.of("note", 1,
                "jobs", List.of("nurse")))));
        assertEquals("attribute.bad_value",
                errorCodeOf(() -> rules.checkAttributes(Target.PERSON, Map.of("jobs", "nurse"))));
        assertEquals(Map.of("target", "PERSON", "name", "jobs"), assertThrows(FuhitoException.class,
                () -> rules.checkAttributes(Target.PERSON, Map.of("note", "a"))).messageParams());
        assertEquals("attribute.unknown",
                errorCodeOf(() -> rules.checkAttributes(Target.ORG_UNIT, Map.of("note", "a"))));
        assertEquals("attribute.too_large", errorCodeOf(() -> rules.checkAttributes(Target.ORG_UNIT,
                Map.of("note", "x".repeat(70_000)))));
    }
}
