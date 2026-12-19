package net.exoego.keycloak.fuhito.domain;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IdKindTest {

    private static final String ID = "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e";

    private static final Map<ExternalId.ResourceKind, Class<? extends ExtensionId>> TYPES = Map.ofEntries(
            Map.entry(ExternalId.ResourceKind.ORG_UNIT, OrgUnitId.class),
            Map.entry(ExternalId.ResourceKind.PERSON, PersonId.class),
            Map.entry(ExternalId.ResourceKind.PERIOD_OF_SERVICE, PeriodOfServiceId.class),
            Map.entry(ExternalId.ResourceKind.ASSIGNMENT, AssignmentId.class),
            Map.entry(ExternalId.ResourceKind.QUALIFICATION, QualificationId.class),
            Map.entry(ExternalId.ResourceKind.REPORTING_LINE, ReportingLineId.class),
            Map.entry(ExternalId.ResourceKind.UNIT_ROLE, UnitRoleId.class),
            Map.entry(ExternalId.ResourceKind.CHANGE_ORDER, ChangeOrderId.class),
            Map.entry(ExternalId.ResourceKind.REF_ITEM, RefItemId.class),
            Map.entry(ExternalId.ResourceKind.REF_KIND, RefKindId.class),
            Map.entry(ExternalId.ResourceKind.HIERARCHY, HierarchyId.class),
            Map.entry(ExternalId.ResourceKind.ATTRIBUTE_DEFINITION, AttributeDefinitionId.class));

    @Test
    void eachKindGivesTheIdOfItsOwnType() {
        assertEquals(ExternalId.ResourceKind.values().length, TYPES.size());
        for (ExternalId.ResourceKind resourceKind : ExternalId.ResourceKind.values()) {
            IdKind<?> kind = IdKind.ofResourceKind(resourceKind);
            ExtensionId id = kind.idOf(ID);

            assertSame(resourceKind, kind.resourceKind());
            assertEquals(TYPES.get(resourceKind), id.getClass(), resourceKind.name());
            assertEquals(ID, id.value());
        }
        assertSame(IdKind.PERSON, IdKind.ofResourceKind(ExternalId.ResourceKind.PERSON));
        assertEquals(new PersonId(ID), IdKind.PERSON.idOf(ID));
    }

    @Test
    void aKindTakesOnlyTheTextOfAnId() {
        assertThrows(IllegalArgumentException.class, () -> IdKind.ORG_UNIT.idOf("ward"));
    }
}
