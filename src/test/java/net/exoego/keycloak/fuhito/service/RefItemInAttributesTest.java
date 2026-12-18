package net.exoego.keycloak.fuhito.service;

import java.util.List;
import java.util.Map;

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
                    new MemoryAttributeValueStore(), store, kind -> true);
    private final RefItemService service = new RefItemService(store, definitions, kind -> true);

    private RefItem createItem(String kind, String code) {
        return service.createItem(kind, code, "en", englishNames(code), null, null, RefItemService.Marks.NONE);
    }

    @Test
    void anItemWhoseCodeAnAttributeOfItsKindHasStays() {
        RefItem site = createItem("site", "tokyo");
        definitions.createDefinition("ASSIGNMENT", "sites", "REF_ITEM", "site", true, null, null);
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
        definitions.createDefinition("PERSON", "note", "STRING", null, null, null, null);
        definitions.createDefinition("PERSON", "region", "REF_ITEM", "region", null, null, null);
        definitions.createDefinition("ASSIGNMENT", "sites", "REF_ITEM", "site", true, null, null);
        store.attributeValues.add(List.of("PERSON", "note", "tokyo"));
        store.attributeValues.add(List.of("ASSIGNMENT", "sites", "tokyo"));

        service.deleteItem(region.id());

        assertEquals("ref_item.not_found",
                assertThrows(FuhitoException.class, () -> service.getItem(region.id())).errorCode());
    }

    @Test
    void anItemThatNoValueHasGoes() {
        RefItem site = createItem("site", "osaka");
        definitions.createDefinition("PERSON", "site", "REF_ITEM", "site", null, null, null);
        store.attributeValues.add(List.of("PERSON", "site", "tokyo"));

        service.deleteItem(site.id());

        assertEquals("ref_item.not_found",
                assertThrows(FuhitoException.class, () -> service.getItem(site.id())).errorCode());
    }
}
