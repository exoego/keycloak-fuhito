package net.exoego.keycloak.fuhito.domain;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ChangeLogEntryTest {

    private static final UserId ADMIN = new UserId("admin");

    private static final Instant AT = Instant.parse("2026-04-01T00:00:00Z");
    private static final ChangeOrderId ORDER = new ChangeOrderId("00000000-0000-4000-8000-0000000000c0");

    @Test
    void aWriteHasItsUserAndNoCause() {
        ChangeLogEntry entry = ChangeLogEntry.ofWrite("e1", AT, ADMIN,
                new ResourceChange(ResourceType.FUHITO_ORG_UNIT, "u1", ChangeLogEntry.Change.CREATE,
                        "fuhito/org-units/u1"),
                ORDER);

        assertEquals(new ChangeLogEntry("e1", 0, AT, ChangeLogEntry.EntryKind.WRITE, ADMIN,
                ResourceType.FUHITO_ORG_UNIT, "u1", ChangeLogEntry.Change.CREATE, "fuhito/org-units/u1", ORDER, null,
                null), entry);
    }

    @Test
    void aPropagatedChangeHasNoUserAndThePathOfItsResource() {
        ChangeLogEntry entry = ChangeLogEntry.ofPropagatedChange("e2", AT,
                new PropagatedChange(DerivedValue.KEYCLOAK_ORGANIZATION_ID, "u1"), ChangeLogEntry.Cause.WRITE, 41L,
                ORDER);

        assertEquals(new ChangeLogEntry("e2", 0, AT, ChangeLogEntry.EntryKind.PROPAGATED, null,
                ResourceType.FUHITO_ORG_UNIT, "u1", ChangeLogEntry.Change.UPDATE, "fuhito/org-units/u1", ORDER,
                ChangeLogEntry.Cause.WRITE, 41L), entry);
    }

    @Test
    void aWriteMakesThePropagatedChangeOfAReadThatItChangedWithItsTimeAndItsChangeOrder() {
        ChangeLogEntry write = new ChangeLogEntry("e1", 41, AT, ChangeLogEntry.EntryKind.WRITE, ADMIN,
                ResourceType.FUHITO_PERSON, "p1", ChangeLogEntry.Change.UPDATE, "fuhito/people/p1", ORDER, null, null);

        assertEquals(ChangeLogEntry.ofPropagatedChange("e2", AT,
                new PropagatedChange(DerivedValue.ASSIGNMENT_USER_ID, "a1"), ChangeLogEntry.Cause.WRITE, 41L, ORDER),
                write.causedChange("e2", new PropagatedChange(DerivedValue.ASSIGNMENT_USER_ID, "a1")));
    }

    @Test
    void eachDerivedValueSaysWhatItIsReadFromAndWhichWritesChangeIt() {
        assertEquals(List.of("KEYCLOAK_ORGANIZATION_ID", "PERIOD_OF_SERVICE_USER_ID", "ASSIGNMENT_USER_ID",
                "ASSIGNMENT_ENDED_ON_START", "QUALIFICATION_USER_ID", "UNIT_ROLE_USER_ID",
                "REPORTING_LINE_MANAGER_USER_ID", "PERSON_NAME", "ORG_UNIT_EFFECTIVE_WORK_LOCATION",
                "ORG_UNIT_EFFECTIVE_COST_CENTER", "ASSIGNMENT_EFFECTIVE_WORK_LOCATION",
                "ASSIGNMENT_EFFECTIVE_COST_CENTER"),
                Arrays.stream(DerivedValue.values()).map(Enum::name).toList());
        for (DerivedValue value : DerivedValue.values()) {
            assertFalse(value.fieldName().isBlank(), value.name());
            assertFalse(value.readFrom().isBlank(), value.name());
            assertFalse(value.changedBy().isBlank(), value.name());
        }
        DerivedValue link = DerivedValue.KEYCLOAK_ORGANIZATION_ID;
        assertEquals(List.of("FUHITO_ORG_UNIT", "fuhito/org-units/u1", "keycloakOrganizationId"),
                List.of(link.resourceType().name(), link.resourcePath("u1"), link.fieldName()));
        DerivedValue manager = DerivedValue.REPORTING_LINE_MANAGER_USER_ID;
        assertEquals(List.of("FUHITO_REPORTING_LINE", "fuhito/reporting-lines/l1", "managerUserId"),
                List.of(manager.resourceType().name(), manager.resourcePath("l1"), manager.fieldName()));
        DerivedValue ended = DerivedValue.ASSIGNMENT_ENDED_ON_START;
        assertEquals(List.of("FUHITO_ASSIGNMENT", "fuhito/assignments/a1", "endedOnStart"),
                List.of(ended.resourceType().name(), ended.resourcePath("a1"), ended.fieldName()));
        DerivedValue name = DerivedValue.PERSON_NAME;
        assertEquals(List.of("FUHITO_PERSON", "fuhito/people/p1", "name"),
                List.of(name.resourceType().name(), name.resourcePath("p1"), name.fieldName()));
        DerivedValue place = DerivedValue.ASSIGNMENT_EFFECTIVE_COST_CENTER;
        assertEquals(List.of("FUHITO_ASSIGNMENT", "fuhito/assignments/a1", "effectiveCostCenter"),
                List.of(place.resourceType().name(), place.resourcePath("a1"), place.fieldName()));
    }
}
