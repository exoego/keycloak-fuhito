package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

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
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.RestoreDocument.idNamed;
import static net.exoego.keycloak.fuhito.service.RestoreDocument.uuidOf;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RestoreKindsTest {

    // Each fixed kind has an item whose ID is the name of the kind.
    private static List<RealmExport.Item> itemsOf(String... realmKinds) {
        return Stream.concat(Arrays.stream(RefKind.values()).map(RefKind::name), Arrays.stream(realmKinds))
                .map(kind -> new RealmExport.Item(idNamed(kind, RefItemId::new), 1L, kind,
                        kind.toLowerCase(Locale.ROOT), 0, Map.of(), true, false,
                        kind.equals("UNIT_TYPE") ? "ORDINARY_UNIT" : null, List.of()))
                .toList();
    }

    private static RealmExport documentWith(List<RealmExport.Item> items, List<RealmExport.Definition> definitions,
            String gradeId) {
        RealmExport.Unit unit = new RealmExport.Unit(idNamed("u-1", OrgUnitId::new), 1L, null, null, null,
                List.of(new RealmExport.Version(idNamed("v-1", OrgUnitVersionId::new), LocalDate.parse("2020-04-01"),
                null, null, "ja", Map.of(), idNamed("UNIT_TYPE", RefItemId::new),
                idNamed("WORK_LOCATION", RefItemId::new), idNamed("COST_CENTER", RefItemId::new), 0, Map.of())),
                List.of(), List.of(), null);
        RealmExport.Terms terms = new RealmExport.Terms(idNamed("t-1", PeriodOfServiceTermsId::new),
                LocalDate.parse("2020-04-01"), null, idNamed("EMPLOYMENT_TYPE", RefItemId::new),
                idNamed(gradeId, RefItemId::new), "ON_LEAVE", idNamed("LEAVE_REASON", RefItemId::new), null, null,
                Map.of());
        RealmExport.PeriodOfServiceRow inside = new RealmExport.PeriodOfServiceRow(idNamed("e-1",
                PeriodOfServiceId::new), 1L, idNamed("e-1", EmploymentId::new), idNamed("p-1", PersonId::new),
                idNamed("u-1", OrgUnitId::new), null, LocalDate.parse("2020-04-01"), LocalDate.parse("2021-04-01"),
                null, idNamed("END_REASON", RefItemId::new), null, null, List.of(terms));
        RealmExport.PeriodOfServiceRow outside = new RealmExport.PeriodOfServiceRow(idNamed("e-2",
                PeriodOfServiceId::new), 1L, idNamed("e-2", EmploymentId::new), idNamed("p-1", PersonId::new), null,
                idNamed("EXTERNAL_EMPLOYER", RefItemId::new), LocalDate.parse("2020-04-01"), null, null, null, null,
                null, List.of());
        RealmExport.AssignmentRows assignment = new RealmExport.AssignmentRows(idNamed("a-1", AssignmentId::new), 1L,
                List.of(new RealmExport.Period(idNamed("r-1", AssignmentRowId::new),
                idNamed("e-1", PeriodOfServiceId::new), idNamed("u-1", OrgUnitId::new), LocalDate.parse("2020-04-01"),
                null, idNamed("JOB_TITLE", RefItemId::new), idNamed("OCCUPATION", RefItemId::new),
                idNamed("ASSIGNMENT_KIND", RefItemId::new), idNamed("WORK_LOCATION", RefItemId::new),
                idNamed("COST_CENTER", RefItemId::new), false, true, null, 0, Map.of(), null)));
        return new RealmExport(RealmExport.FORMAT,
                List.of(new RealmExport.ExportRefKind(idNamed("k-1", RefKindId::new), 1L, "site", "ja", Map.of())),
                items, definitions, null, List.of(unit), null, List.of(inside, outside), List.of(assignment), null,
                List.of(new RealmExport.Role(idNamed("ur-1", UnitRoleId::new), 1L,
                        idNamed("e-1", PeriodOfServiceId::new), idNamed("u-1", OrgUnitId::new),
                        idNamed("UNIT_ROLE", RefItemId::new), false,
                LocalDate.parse("2020-04-01"), null)),
                List.of(new RealmExport.QualificationRow(idNamed("q-1", QualificationId::new), 1L,
                        idNamed("p-1", PersonId::new), idNamed("QUALIFICATION", RefItemId::new), null,
                LocalDate.parse("2020-04-01"), null,
                        Map.of(), null)), null, null, null);
    }

    private static RealmExport.Definition newDefinition(String type, String refKind) {
        return new RealmExport.Definition(idNamed("d-1", AttributeDefinitionId::new), 1L, "PERSON", "place", type,
                refKind, false, false);
    }

    private static void assertBroken(RealmExport document, String list, String id, String field, String rule) {
        FuhitoException e = assertThrows(FuhitoException.class, () -> RestoreKinds.checkDocument(document));
        assertEquals("restore.bad_value", e.errorCode());
        assertEquals(Map.of("list", list, "id", uuidOf(id), "field", field, "rule", rule), e.messageParams());
    }

    @Test
    void eachFieldNamesAnItemOfItsKind() {
        assertDoesNotThrow(() -> RestoreKinds.checkDocument(documentWith(itemsOf("site"),
                List.of(newDefinition("REF_ITEM", "site"),
                        new RealmExport.Definition(idNamed("d-2", AttributeDefinitionId::new), 1L, "PERSON", "note",
                        "STRING", null, false, false)), "GRADE")));
        assertBroken(documentWith(itemsOf(), List.of(), "UNIT_ROLE"), "period-of-service-terms", "t-1", "gradeId",
                "ref_item.unknown");
    }

    @Test
    void aKindOfTheExportIsNotAFixedKindInAnyCase() {
        for (String code : List.of("grade", "GRADE", "Grade")) {
            assertBroken(new RealmExport(RealmExport.FORMAT,
                    List.of(new RealmExport.ExportRefKind(idNamed("k-1", RefKindId::new), 1L, code, "ja", Map.of())),
                    null, null, null, null, null, null, null, null, null, null, null, null, null), "ref-kinds", "k-1",
                    "code", "ref_kind.code_taken");
        }
    }

    @Test
    void anItemOrADefinitionHasAKindOfTheExport() {
        assertBroken(documentWith(itemsOf("SITE"), List.of(), null), "ref-items", "SITE", "kind", "invalid.kind");
        assertBroken(documentWith(itemsOf(), List.of(newDefinition("REF_ITEM", "building")), null),
                "attribute-definitions", "d-1", "refKind", "invalid.choice");
        assertBroken(documentWith(itemsOf(), List.of(newDefinition("REF_ITEM", null)), null), "attribute-definitions",
                "d-1", "refKind", "attribute.ref_kind");
        assertBroken(documentWith(itemsOf(), List.of(newDefinition("DATE", "GRADE")), null), "attribute-definitions",
                "d-1", "refKind", "attribute.ref_kind");
    }
}
