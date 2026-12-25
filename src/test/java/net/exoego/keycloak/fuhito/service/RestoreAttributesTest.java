package net.exoego.keycloak.fuhito.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AssignmentRowId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.OrgUnitVersionId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTermsId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.uuidOf;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RestoreAttributesTest {

    private static RealmExport.Definition newDefinition(String target, String name, String type, String refKind,
            boolean multiple, boolean required) {
        return new RealmExport.Definition(idNamed("d-" + target + "-" + name, AttributeDefinitionId::new), 1L, target,
                name, type, refKind, multiple, required);
    }

    private static RealmExport.Item newItem(String id, String kind, String code, Map<String, Object> attributes) {
        return new RealmExport.Item(idNamed(id, RefItemId::new), 1L, kind, code, 0, attributes, true, false,
                kind.equals("UNIT_TYPE") ? "ORDINARY_UNIT" : null, List.of());
    }

    // Each list has one row, whose ID gives its attributes. The org unit has the past version v-0 and the version v-1.
    private static RealmExport documentWith(List<RealmExport.Definition> definitions,
            Map<String, Map<String, Object>> attributes) {
        Map<String, Map<String, Object>> of = new HashMap<>(attributes);
        List<String> ids = List.of("g1", "v-0", "v-1", "p-1", "t-1", "r-1", "q-1");
        ids.forEach(id -> of.putIfAbsent(id, Map.of()));
        RealmExport.Unit unit = new RealmExport.Unit(idNamed("u-1", OrgUnitId::new), 1L, null, null, null, List.of(
                new RealmExport.Version(idNamed("v-0", OrgUnitVersionId::new), LocalDate.parse("2019-04-01"),
                        LocalDate.parse("2020-04-01"), null,
                "ja", Map.of(), null, null, null, 0,
                        of.get("v-0")),
                new RealmExport.Version(idNamed("v-1", OrgUnitVersionId::new), LocalDate.parse("2020-04-01"), null,
                        null, "ja", Map.of(), null, null,
                null, 0,
                        of.get("v-1"))), List.of(), List.of(), null);
        RealmExport.Terms terms = new RealmExport.Terms(idNamed("t-1", PeriodOfServiceTermsId::new),
                LocalDate.parse("2020-04-01"), null, null, null, "ACTIVE", null, null, null, of.get("t-1"));
        RealmExport.PeriodOfServiceRow periodOfService = new RealmExport.PeriodOfServiceRow(idNamed("e-1",
                PeriodOfServiceId::new), 1L, idNamed("e-1", EmploymentId::new), idNamed("p-1", PersonId::new),
                idNamed("u-1", OrgUnitId::new), null, LocalDate.parse("2020-04-01"), null, null, null, null, null,
                List.of(terms));
        RealmExport.AssignmentRows assignment = new RealmExport.AssignmentRows(idNamed("a-1", AssignmentId::new), 1L,
                List.of(new RealmExport.Period(idNamed("r-1", AssignmentRowId::new),
                idNamed("e-1", PeriodOfServiceId::new), idNamed("u-1", OrgUnitId::new), LocalDate.parse("2020-04-01"),
                null, null, null, null, null, null, false, true, null, 0, of.get("r-1"), null)));
        return new RealmExport(RealmExport.FORMAT, null, List.of(newItem("g1", "GRADE", "g1", of.get("g1")),
                newItem("approver", "UNIT_ROLE", "approver", Map.of())), definitions, null, List.of(unit),
                List.of(new RealmExport.PersonRow(idNamed("p-1", PersonId::new), 1L, null, null, null, of.get("p-1"),
                        null, null)),
                List.of(periodOfService), List.of(assignment), null, null,
                List.of(new RealmExport.QualificationRow(idNamed("q-1", QualificationId::new), 1L,
                        idNamed("p-1", PersonId::new), idNamed("lic", RefItemId::new), null,
                        LocalDate.parse("2020-04-01"),
                null,
                        of.get("q-1"), null)), null, null, null);
    }

    private static void assertBroken(RealmExport document, String list, String id, String field, String rule) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> RestoreAttributes.checkDocument(document));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", list, "id", uuidOf(id), "field", field, "rule", rule), e.messageParams());
    }

    @Test
    void attributesThatMeetTheDefinitionsOfTheExportPass() {
        assertDoesNotThrow(() -> RestoreAttributes.checkDocument(documentWith(List.of(
                newDefinition("REF_ITEM", "rank", "NUMBER", null, false, false),
                newDefinition("ORG_UNIT", "beds", "NUMBER", null, false, true),
                newDefinition("ORG_UNIT", "open", "BOOLEAN", null, false, false),
                newDefinition("PERSON", "grades", "REF_ITEM", "GRADE", true, true),
                newDefinition("PERIOD_OF_SERVICE_TERMS", "since", "DATE", null, false, false),
                newDefinition("ASSIGNMENT", "shifts", "STRING", null, true, false),
                newDefinition("QUALIFICATION", "note", "STRING", null, false, false)), Map.of(
                "g1", Map.of("rank", 1),
                "v-0", Map.of("beds", 10),
                "v-1", Map.of("beds", new BigDecimal("1.5"), "open", true),
                "p-1", Map.of("grades", List.of("g1")),
                "t-1", Map.of("since", "2020-04-01"),
                "r-1", Map.of("shifts", List.of("night", "day")),
                "q-1", Map.of("note", "a")))));
    }

    @Test
    void aNameWithNoDefinitionFailsInEveryList() {
        List<RealmExport.Definition> definitions = List.of(newDefinition("PERSON", "note", "STRING", null, false,
                false));
        Map<String, String> lists = Map.of("g1", "ref-items", "v-0", "org-unit-versions", "v-1", "org-unit-versions",
                "p-1", "people", "t-1", "period-of-service-terms", "r-1", "assignments", "q-1", "qualifications");
        lists.forEach((id, list) -> assertBroken(documentWith(definitions, Map.of(id, Map.of("other", "a"))), list, id,
                "attributes.other", "attribute.unknown"));
        // A name of another target has no definition either.
        assertBroken(documentWith(definitions, Map.of("t-1", Map.of("note", "a"))), "period-of-service-terms", "t-1",
                "attributes.note", "attribute.unknown");
    }

    @Test
    void aValueThatBreaksItsDefinitionFails() {
        List<RealmExport.Definition> definitions = List.of(newDefinition("PERSON", "note", "STRING", null, false,
                false), newDefinition("PERSON", "tags", "STRING", null, true, false),
                newDefinition("PERSON", "grade", "REF_ITEM", "GRADE", false, false),
                newDefinition("PERSON", "beds", "NUMBER", null, false, false));
        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("note", 1), Map.of("note", List.of("a")),
                Map.of("tags", "a"), Map.of("grade", "g9"), Map.of("grade", "approver"),
                Map.of("beds", new BigDecimal("1e400")))) {
            String name = bad.keySet().iterator().next();
            assertBroken(documentWith(definitions, Map.of("p-1", bad)), "people", "p-1", "attributes." + name,
                    "attribute.bad_value");
        }
    }

    @Test
    void aTextOfTheTypeStringWithSpacesAroundItFails() {
        List<RealmExport.Definition> definitions = List.of(newDefinition("PERSON", "note", "STRING", null, false,
                false), newDefinition("PERSON", "tags", "STRING", null, true, false));
        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("note", " a"), Map.of("note", "a\n"),
                Map.of("tags", List.of("a", "b　")))) {
            String name = bad.keySet().iterator().next();
            assertBroken(documentWith(definitions, Map.of("p-1", bad)), "people", "p-1", "attributes." + name,
                    "invalid.surrounding_space");
        }
    }

    @Test
    void aRequiredValueIsInEveryRowAndVersion() {
        List<RealmExport.Definition> definitions = List.of(newDefinition("ORG_UNIT", "beds", "NUMBER", null, false,
                true), newDefinition("PERIOD_OF_SERVICE_TERMS", "rank", "STRING", null, false, true));

        assertBroken(documentWith(definitions, Map.of("v-1", Map.of("beds", 1), "t-1", Map.of("rank", "a"))),
                "org-unit-versions", "v-0", "attributes.beds", "attribute.required");
        assertBroken(documentWith(definitions, Map.of("v-0", Map.of("beds", 1), "v-1", Map.of("beds", 1))),
                "period-of-service-terms", "t-1", "attributes.rank", "attribute.required");
    }

    @Test
    void aPastVersionThatBreaksARuleFails() {
        assertBroken(documentWith(List.of(newDefinition("ORG_UNIT", "beds", "NUMBER", null, false, false)),
                Map.of("v-0", Map.of("beds", "ten"), "v-1", Map.of("beds", 10))), "org-unit-versions", "v-0",
                "attributes.beds", "attribute.bad_value");
    }

    // A write leaves out a name with null, so an export never gives one. A name with no definition fails first, as in
    // a write.
    @Test
    void aNameWithNullFailsWithNoRule() {
        Map<String, Object> withNull = new HashMap<>();
        withNull.put("note", null);
        List<RealmExport.Definition> definitions = List.of(newDefinition("PERSON", "note", "STRING", null, false,
                false));
        FuhitoException e = assertThrows(FuhitoException.class,
                () -> RestoreAttributes.checkDocument(documentWith(definitions, Map.of("p-1", withNull))));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", "people", "id", uuidOf("p-1"), "field", "attributes.note"), e.messageParams());
        assertBroken(documentWith(definitions, Map.of("q-1", withNull)), "qualifications", "q-1", "attributes.note",
                "attribute.unknown");
    }

    @Test
    void attributesOfMoreThan64KiBNameNoAttribute() {
        assertBroken(documentWith(List.of(newDefinition("PERSON", "note", "STRING", null, false, false)),
                Map.of("p-1", Map.of("note", "x".repeat(70_000)))), "people", "p-1", "attributes",
                "attribute.too_large");
    }
}
