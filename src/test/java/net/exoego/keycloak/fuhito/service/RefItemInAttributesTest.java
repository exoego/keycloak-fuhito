package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.RefItem;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.ItemNames.englishNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RefItemInAttributesTest {

    private final MemoryRefItemStore store = new MemoryRefItemStore();
    private final AttributeDefinitionService definitions =
            new AttributeDefinitionService(new MemoryAttributeDefinitionStore(),
                    new MemoryAttributeValueStore(), store, kind -> true, OrgUnitAccess.ANY);
    private final RefItemService service = new RefItemService(store, definitions, kind -> true);

    private RefItem createItem(String kind, String code) {
        return service.createItem(TestIds.refKindCode(kind), TestIds.anyRefItemCode(code),
                new RefItemValues(TestIds.languageOf("en"), englishNames(code), null, null), RefItemService.Marks.NONE);
    }

    @Test
    void anItemWhoseCodeAnAttributeOfItsKindHasStays() {
        RefItem site = createItem("site", "tokyo");
        definitions.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.ASSIGNMENT, "sites", AttributeDefinition.Type.REF_ITEM)
                .withRefKind(TestIds.refKindCode("site")).withMultiple(true));
        store.attributeValues.add(List.of("ASSIGNMENT", "sites", "tokyo"));

        FuhitoException e = assertThrows(FuhitoException.class, () -> service.deleteItem(site.id()));

        assertEquals(FuhitoException.Reason.CONFLICT, e.failureReason());
        assertEquals("ref_item.in_use", e.errorCode());
        assertEquals(Map.of("id", site.id().value(), "target", "ASSIGNMENT", "name", "sites"), e.messageParams());
        assertEquals(site, service.getItem(site.id()));
    }

    @Test
    void onlyAnAttributeOfTheTypeRefItemForTheKindCounts() {
        createItem("site", "tokyo");
        RefItem region = createItem("region", "tokyo");
        definitions.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.PERSON, "note", AttributeDefinition.Type.STRING));
        definitions.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.PERSON, "region", AttributeDefinition.Type.REF_ITEM)
                .withRefKind(TestIds.refKindCode("region")));
        definitions.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.ASSIGNMENT, "sites", AttributeDefinition.Type.REF_ITEM)
                .withRefKind(TestIds.refKindCode("site")).withMultiple(true));
        store.attributeValues.add(List.of("PERSON", "note", "tokyo"));
        store.attributeValues.add(List.of("ASSIGNMENT", "sites", "tokyo"));

        service.deleteItem(region.id());

        assertEquals("ref_item.not_found",
                assertThrows(FuhitoException.class, () -> service.getItem(region.id())).errorCode());
    }

    @Test
    void anItemThatNoValueHasGoes() {
        RefItem site = createItem("site", "osaka");
        definitions.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.PERSON, "site", AttributeDefinition.Type.REF_ITEM)
                .withRefKind(TestIds.refKindCode("site")));
        store.attributeValues.add(List.of("PERSON", "site", "tokyo"));

        service.deleteItem(site.id());

        assertEquals("ref_item.not_found",
                assertThrows(FuhitoException.class, () -> service.getItem(site.id())).errorCode());
    }
}
