package net.exoego.keycloak.fuhito.domain;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IdKindTest {

    private static final String ID = "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e";

    private static final Map<ExternalIdRow.ResourceKind, Class<? extends ExtensionId>> TYPES = Map.ofEntries(
            Map.entry(ExternalIdRow.ResourceKind.ORG_UNIT, OrgUnitId.class),
            Map.entry(ExternalIdRow.ResourceKind.PERSON, PersonId.class),
            Map.entry(ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, PeriodOfServiceId.class),
            Map.entry(ExternalIdRow.ResourceKind.ASSIGNMENT, AssignmentId.class),
            Map.entry(ExternalIdRow.ResourceKind.QUALIFICATION, QualificationId.class),
            Map.entry(ExternalIdRow.ResourceKind.REPORTING_LINE, ReportingLineId.class),
            Map.entry(ExternalIdRow.ResourceKind.UNIT_ROLE, UnitRoleId.class),
            Map.entry(ExternalIdRow.ResourceKind.CHANGE_ORDER, ChangeOrderId.class),
            Map.entry(ExternalIdRow.ResourceKind.REF_ITEM, RefItemId.class),
            Map.entry(ExternalIdRow.ResourceKind.REF_KIND, RefKindId.class),
            Map.entry(ExternalIdRow.ResourceKind.HIERARCHY, HierarchyId.class),
            Map.entry(ExternalIdRow.ResourceKind.ATTRIBUTE_DEFINITION, AttributeDefinitionId.class));

    @Test
    void eachKindGivesTheIdOfItsOwnType() {
        assertEquals(ExternalIdRow.ResourceKind.values().length, TYPES.size());
        for (ExternalIdRow.ResourceKind resourceKind : ExternalIdRow.ResourceKind.values()) {
            IdKind<?> kind = IdKind.ofResourceKind(resourceKind);
            ResourceId<?> id = kind.idOf(ID);

            assertSame(resourceKind, kind.resourceKind());
            assertEquals(TYPES.get(resourceKind), id.getClass(), resourceKind.name());
            assertEquals(ID, id.value());
            assertSame(kind, id.idKind());
            assertSame(resourceKind, id.resourceKind());
        }
        assertSame(IdKind.PERSON, IdKind.ofResourceKind(ExternalIdRow.ResourceKind.PERSON));
        assertEquals(new PersonId(ID), IdKind.PERSON.idOf(ID));
    }

    @Test
    void aKindTakesOnlyTheTextOfAnId() {
        assertThrows(IllegalArgumentException.class, () -> IdKind.ORG_UNIT.idOf("ward"));
    }
}
