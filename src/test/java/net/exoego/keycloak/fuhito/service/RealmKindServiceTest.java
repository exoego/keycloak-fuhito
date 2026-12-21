package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.store.RealmKindStore;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealmKindServiceTest {

    private final List<RealmKind> rows = new ArrayList<>();
    private final RealmKindStore store = new RealmKindStore() {
        @Override
        public List<RealmKind> listAll() {
            return rows.stream().sorted(java.util.Comparator.comparing(RealmKind::code)).toList();
        }

        @Override
        public Optional<RealmKind> findByCode(String code) {
            return rows.stream().filter(kind -> kind.code().equals(code)).findFirst();
        }

        @Override
        public Optional<String> codeOf(RefKindId id) {
            return rows.stream().filter(kind -> kind.id().equals(id)).map(RealmKind::code).findFirst();
        }

        @Override
        public void insertNew(RealmKind kind) {
            rows.add(kind);
        }

        @Override
        public void updateExisting(RealmKind kind) {
            rows.replaceAll(stored -> stored.id().equals(kind.id()) ? kind : stored);
        }

        @Override
        public void deleteById(RefKindId id) {
            rows.removeIf(kind -> kind.id().equals(id));
        }
    };
    private final MemoryRefItemStore items = new MemoryRefItemStore();
    private final MemoryAttributeDefinitionStore definitionStore = new MemoryAttributeDefinitionStore();
    private final RealmKindService kinds = new RealmKindService(store, items, definitionStore);
    private final RefItemService refItems = new RefItemService(items, AttributeRules.NONE, kinds::isKnown);

    private static String errorCodeOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    @Test
    void aRealmAddsAKindAndItsItemsAreReferenceItems() {
        RealmKindService.View location = kinds.createKind("work-location", "ja",
                Map.of("ja", new RefKindName("勤務地"), "en-us", new RefKindName("Work location")));

        assertFalse(location.fixed());
        assertEquals(new Localized<>("ja", Map.of("ja", new RefKindName("勤務地"), "en-us",
                new RefKindName("Work location"))), location.names());
        assertEquals(RefKind.values().length + 1, kinds.listKinds().size());
        assertTrue(kinds.listKinds().getFirst().fixed());
        assertEquals("work-location", kinds.listKinds().getLast().code());
        assertTrue(kinds.isKnown("work-location"));
        assertTrue(kinds.isKnown("GRADE"));
        assertFalse(kinds.isKnown("cost-center"));

        refItems.createItem("work-location", "tokyo", "ja", ItemNames.japaneseNames("東京"), null, null,
                RefItemService.Marks.NONE);
        assertEquals(List.of("tokyo"),
                refItems.listItems("work-location", false, null, Page.ofRequest(null, null)).stream()
                .map(item -> item.code()).toList());
        assertEquals("invalid.kind", errorCodeOf(() -> refItems.createItem("cost-center", "c1", "en",
                ItemNames.englishNames("C1"), null, null, RefItemService.Marks.NONE)));
        assertEquals("ref_item.lateral_kind", errorCodeOf(() -> refItems.createItem("work-location", "osaka", "ja",
                ItemNames.japaneseNames("大阪"), null, null, new RefItemService.Marks(null, null, true))));

        // An attribute can point to the kind of the realm.
        AttributeDefinitionService definitions = new AttributeDefinitionService(definitionStore,
                new MemoryAttributeValueStore(), items, kinds::isKnown);
        AttributeDefinition workLocation = definitions.createDefinition(AttributeDefinition.Target.ASSIGNMENT,
                "workLocation", AttributeDefinition.Type.REF_ITEM, "work-location", null, null, null).definition();
        assertEquals(Map.of("workLocation", "tokyo"), definitions.checkAttributes(Target.ASSIGNMENT,
                Map.of("workLocation", "tokyo")));
        assertEquals("attribute.bad_value", errorCodeOf(() -> definitions.checkAttributes(Target.ASSIGNMENT,
                Map.of("workLocation", "osaka"))));
        assertEquals("invalid.choice",
                errorCodeOf(() -> definitions.createDefinition(AttributeDefinition.Target.ASSIGNMENT, "cost",
                AttributeDefinition.Type.REF_ITEM, "cost-center", null, null, null)));

        assertEquals("ref_kind.in_use", errorCodeOf(() -> kinds.deleteKind("work-location")));
        refItems.deleteItem(refItems.listItems("work-location", true, null, Page.ofRequest(null, null)).getFirst()
                .id());
        // The definition still has the kind.
        FuhitoException used = assertThrows(FuhitoException.class, () -> kinds.deleteKind("work-location"));
        assertEquals("ref_kind.in_use", used.errorCode());
        assertEquals(Map.of("code", "work-location", "target", "ASSIGNMENT", "name", "workLocation"),
                used.messageParams());
        definitions.deleteDefinition(workLocation.id(), false);
        kinds.deleteKind("work-location");
        assertFalse(kinds.isKnown("work-location"));
    }

    @Test
    void aRenameGivesTheKindOtherNames() {
        kinds.createKind("site", "ja", japaneseNames("拠点"));

        RealmKindService.View renamed = kinds.renameKind("site", "en",
                Map.of("en", new RefKindName("Site"), "ja", new RefKindName("拠点")));

        assertEquals(new Localized<>("en", Map.of("en", new RefKindName("Site"), "ja", new RefKindName("拠点"))),
                renamed.names());
        assertEquals(renamed, kinds.getKind("site"));
        assertEquals("ref_kind.not_found", errorCodeOf(() -> kinds.renameKind("nope", "ja", japaneseNames("X"))));
        assertEquals("invalid.primary_language",
                errorCodeOf(() -> kinds.renameKind("site", "en", japaneseNames("拠点"))));
    }

    @Test
    void rejectsABadKind() {
        kinds.createKind("site", "ja", japaneseNames("拠点"));

        assertEquals("ref_kind.code_taken", errorCodeOf(() -> kinds.createKind("site", "ja", japaneseNames("拠点"))));
        assertEquals("ref_kind.code_taken", errorCodeOf(() -> kinds.createKind("grade", "ja", japaneseNames("等級"))));
        assertEquals("invalid.code", errorCodeOf(() -> kinds.createKind("a b", "ja", japaneseNames("X"))));
        assertEquals("invalid.code", errorCodeOf(() -> kinds.createKind("x".repeat(33), "ja", japaneseNames("X"))));
        assertEquals("invalid.name", errorCodeOf(() -> kinds.createKind("other", "ja", japaneseNames(" "))));
        assertEquals("invalid.required", errorCodeOf(() -> kinds.createKind("other", null, japaneseNames("X"))));
        assertEquals("ref_kind.not_found", errorCodeOf(() -> kinds.deleteKind("nope")));
    }

    private static Map<String, RefKindName> japaneseNames(String name) {
        return Map.of("ja", new RefKindName(name));
    }
}
