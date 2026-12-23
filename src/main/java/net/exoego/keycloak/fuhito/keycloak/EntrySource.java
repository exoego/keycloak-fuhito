package net.exoego.keycloak.fuhito.keycloak;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.OrgUnit;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.OrganizationId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.Member;
import net.exoego.keycloak.fuhito.service.OrgUnitState;

/**
 * What an entry in the claim of the assignments is made from.
 *
 * @param member the assignment with its person and its org unit
 * @param language the language of the names
 * @param organizations the organizations of Keycloak
 */
record EntrySource(Member member, Locale language, KeycloakOrganizations organizations) {

    /**
     * Makes the entry. A field with no value is left out.
     *
     * @param fields the fields of the entry
     * @return the entry
     */
    Map<String, Object> entryWith(Set<AssignmentField> fields) {
        Map<String, Object> entry = new LinkedHashMap<>();
        for (AssignmentField field : fields) {
            Object value = readValue(field);
            if (value != null) {
                entry.put(field.claimKey(), value);
            }
        }
        return entry;
    }

    /**
     * Returns the org unit, then the units above it in the default hierarchy. A rollup unit has no path there.
     *
     * @return the units
     */
    Stream<OrgUnit> unitsUpward() {
        return Stream.concat(Stream.of(member.orgUnit()), member.orgUnitPath().reversed().stream())
                .map(OrgUnitState::unit);
    }

    private Object readValue(AssignmentField field) {
        var row = member.assignment();
        var unit = member.orgUnit();
        return switch (field) {
            case ASSIGNMENT_ID -> row.assignmentId().value();
            case ORG_UNIT_ID -> row.orgUnitId().value();
            case ORG_UNIT_NAME -> nameOf(unit);
            case ORG_UNIT_PATH -> unitPath();
            case ORG_UNIT_CODE -> OrgUnitCode.textOf(unit.version().code());
            case UNIT_TYPE -> RefItemCode.textOf(unit.unitType());
            case UNIT_CATEGORY -> unit.unitCategory().name();
            case JOB_TITLE -> RefItemCode.textOf(member.jobTitle());
            case OCCUPATION -> RefItemCode.textOf(member.occupation());
            case KIND -> RefItemCode.textOf(member.kind());
            case EFFECTIVE_WORK_LOCATION -> RefItemCode.textOf(member.places().effectiveWorkLocation());
            case EFFECTIVE_COST_CENTER -> RefItemCode.textOf(member.places().effectiveCostCenter());
            case ORGANIZATION -> organizationAlias();
            case HEAD -> row.head();
            case PRIMARY -> row.primary();
            case STAFF_NUMBER -> StaffNumber.textOf(member.periodOfService().staffNumber());
            case STATUS -> member.terms().status().name();
        };
    }

    private String nameOf(OrgUnitState unit) {
        return unit.version().names().valueIn(language).name();
    }

    private List<Map<String, String>> unitPath() {
        return member.orgUnitPath().stream()
                .map(unit -> Map.of("id", unit.unit().id().value(), "name", nameOf(unit)))
                .toList();
    }

    // The organization that the org unit links, else the one that the nearest unit above links.
    private String organizationAlias() {
        Optional<OrganizationId> nearest = unitsUpward()
                .map(OrgUnit::keycloakOrganizationId)
                .filter(Objects::nonNull)
                .findFirst();
        return nearest.flatMap(organizations::aliasOf).orElse(null);
    }
}
