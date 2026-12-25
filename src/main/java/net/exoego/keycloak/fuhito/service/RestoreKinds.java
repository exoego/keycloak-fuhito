package net.exoego.keycloak.fuhito.service;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.UnitCategory;

import static net.exoego.keycloak.fuhito.service.RestoreRules.brokenRule;
import static net.exoego.keycloak.fuhito.service.RestoreRules.checkRule;
import static net.exoego.keycloak.fuhito.service.RestoreRules.orEmpty;

/**
 * Checks the kinds of reference data in an export. A kind of the export is not a fixed kind in any case. An item has
 * a fixed kind or the code of a kind of the export. An attribute definition names such a kind for the type
 * {@code REF_ITEM}, and only for it. A field that names an item names one of the kind that a write takes for the
 * field. A write finds an item by its kind and its code, so it never takes an item of another kind. An item has only
 * the marks of its kind.
 */
final class RestoreKinds {

    // The error of a write that finds no item of the kind. The other kinds give ref_item.unknown.
    private static final Map<RefKind, String> RULES = Map.of(
            RefKind.UNIT_TYPE, "org_unit.unit_type_unknown",
            RefKind.EXTERNAL_EMPLOYER, "period_of_service.external_employer_unknown");

    // The mark that breaks each rule of the marks.
    private static final Map<String, String> MARKS = Map.of(
            "ref_item.unit_category_kind", "unitCategory",
            "ref_item.acting_head_kind", "actingHead");

    private final Map<RefItemId, String> kinds = new HashMap<>();

    private RestoreKinds(RealmExport document) {
        orEmpty(document.refItems()).forEach(item -> kinds.put(item.id(), item.kind()));
    }

    /**
     * Requires kinds of reference data that are not fixed kinds, known kinds, the marks of the kind of each item, and
     * items of the right kind in every field that names an item.
     *
     * @param document the export, whose values are checked, whose references name rows of the export, and whose IDs
     *        are unique
     * @throws FuhitoException when a kind of the export has the code of a fixed kind in any case, an item or a
     *         definition has an unknown kind, an item has a mark that its kind cannot have, a unit type has no
     *         category, a definition has a kind with a type other than {@code REF_ITEM} or none with it, or a field
     *         names an item of another kind. The error is {@code restore.bad_value} and names the list, the ID of the
     *         row, the field, and the error of the write in {@code rule}.
     */
    static void checkDocument(RealmExport document) {
        Set<String> codes = new HashSet<>();
        for (RealmExport.ExportRefKind kind : orEmpty(document.refKinds())) {
            checkRule("ref-kinds", kind.id(), "code",
                    () -> RealmKindService.requireNotFixed(RefKindCode.ofField("code", kind.code())));
            codes.add(kind.code());
        }
        Predicate<RefKindCode> known = code -> codes.contains(code.value())
                || Arrays.stream(RefKind.values()).anyMatch(code::isCodeOf);
        for (RealmExport.Item item : orEmpty(document.refItems())) {
            checkRule("ref-items", item.id(), "kind",
                    () -> RefItemService.knownKind(RefKindCode.ofField("kind", item.kind()), known));
            try {
                RefItemMarks.requireAllowed(RefKindCode.ofStored(item.kind()), new RefItemService.Marks(
                        Checks.optionalEnum("unitCategory", UnitCategory.class, item.unitCategory(), null),
                        item.actingHead()));
            } catch (FuhitoException e) {
                throw brokenRule("ref-items", item.id(), MARKS.get(e.errorCode()), e.errorCode()).causedBy(e);
            }
            if (RefKind.UNIT_TYPE.name().equals(item.kind())) {
                checkRule("ref-items", item.id(), "unitCategory",
                        () -> Checks.requiredValue("unitCategory", item.unitCategory()));
            }
        }
        for (RealmExport.Definition definition : orEmpty(document.attributeDefinitions())) {
            checkRule("attribute-definitions", definition.id(), "refKind", () -> AttributeDefinitionService
                    .requireRefKind(AttributeDefinition.Type.valueOf(definition.type()),
                            RefKindCode.ofOptionalField("refKind", definition.refKind()), known));
        }
        new RestoreKinds(document).requireItems(document);
    }

    private void requireItems(RealmExport document) {
        for (RealmExport.Unit unit : orEmpty(document.orgUnits())) {
            for (RealmExport.Version v : orEmpty(unit.versions())) {
                checkItem("org-unit-versions", v.id(), "unitTypeId", v.unitTypeId(), RefKind.UNIT_TYPE);
                checkItem("org-unit-versions", v.id(), "workLocationId", v.workLocationId(), RefKind.WORK_LOCATION);
                checkItem("org-unit-versions", v.id(), "costCenterId", v.costCenterId(), RefKind.COST_CENTER);
            }
        }
        for (RealmExport.PeriodOfServiceRow e : orEmpty(document.periodsOfService())) {
            checkItem("periods-of-service", e.id(), "externalEmployerId", e.externalEmployerId(),
                    RefKind.EXTERNAL_EMPLOYER);
            checkItem("periods-of-service", e.id(), "endReasonId", e.endReasonId(), RefKind.END_REASON);
            for (RealmExport.Terms t : orEmpty(e.terms())) {
                checkItem("period-of-service-terms", t.id(), "employmentTypeId", t.employmentTypeId(),
                        RefKind.EMPLOYMENT_TYPE);
                checkItem("period-of-service-terms", t.id(), "gradeId", t.gradeId(), RefKind.GRADE);
                checkItem("period-of-service-terms", t.id(), "leaveReasonId", t.leaveReasonId(), RefKind.LEAVE_REASON);
            }
        }
        for (RealmExport.AssignmentRows assignment : orEmpty(document.assignments())) {
            for (RealmExport.Period r : orEmpty(assignment.periods())) {
                checkItem("assignments", r.rowId(), "jobTitleId", r.jobTitleId(), RefKind.JOB_TITLE);
                checkItem("assignments", r.rowId(), "occupationId", r.occupationId(), RefKind.OCCUPATION);
                checkItem("assignments", r.rowId(), "kindId", r.kindId(), RefKind.ASSIGNMENT_KIND);
                checkItem("assignments", r.rowId(), "workLocationId", r.workLocationId(), RefKind.WORK_LOCATION);
                checkItem("assignments", r.rowId(), "costCenterId", r.costCenterId(), RefKind.COST_CENTER);
            }
        }
        orEmpty(document.unitRoles())
                .forEach(r -> checkItem("unit-roles", r.id(), "roleId", r.roleId(), RefKind.UNIT_ROLE));
        orEmpty(document.qualifications())
                .forEach(q -> checkItem("qualifications", q.id(), "kindId", q.kindId(), RefKind.QUALIFICATION));
    }

    private void checkItem(String list, ExtensionId id, String field, RefItemId itemId, RefKind kind) {
        if (itemId != null && !kind.name().equals(kinds.get(itemId))) {
            throw brokenRule(list, id, field, RULES.getOrDefault(kind, "ref_item.unknown"));
        }
    }
}
