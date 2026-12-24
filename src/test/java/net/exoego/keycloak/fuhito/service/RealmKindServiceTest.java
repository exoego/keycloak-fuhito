package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.RealmKind;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.RefKindCode;
import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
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
            return rows.stream().sorted(java.util.Comparator.comparing((RealmKind kind) -> kind.code().value()))
                    .toList();
        }

        @Override
        public Optional<RealmKind> findByCode(RefKindCode code) {
            return rows.stream().filter(kind -> kind.code().equals(code)).findFirst();
        }

        @Override
        public Optional<RefKindCode> codeOf(RefKindId id) {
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
    private final RealmKindService kinds = new RealmKindService(store, items, definitionStore, OrgUnitAccess.ANY);
    private final RefItemService refItems = new RefItemService(items, AttributeRules.NONE, kinds::isKnown);

    private static String errorCodeOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run).errorCode();
    }

    @Test
    void aRealmAddsAKindAndItsItemsAreReferenceItems() {
        RealmKindService.View location = kinds.createKind(TestIds.refKindCode("work-location"),
                TestIds.languageOf("ja"),
                Map.of(TestIds.languageOf("ja"), new RefKindName("勤務地"), TestIds.languageOf("en-US"),
                new RefKindName("Work location")));

        assertFalse(location.fixed());
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"), new RefKindName("勤務地"),
                TestIds.languageOf("en-US"), new RefKindName("Work location"))), location.names());
        assertEquals(RefKind.values().length + 1, kinds.listKinds().size());
        assertTrue(kinds.listKinds().getFirst().fixed());
        assertEquals(TestIds.refKindCode("work-location"), kinds.listKinds().getLast().code());
        assertTrue(kinds.isKnown(TestIds.refKindCode("work-location")));
        assertTrue(kinds.isKnown(TestIds.refKindCode("GRADE")));
        assertFalse(kinds.isKnown(TestIds.refKindCode("cost-center")));

        refItems.createItem(TestIds.refKindCode("work-location"), TestIds.anyRefItemCode("tokyo"),
                new RefItemValues(TestIds.languageOf("ja"), ItemNames.japaneseNames("東京"), null, null),
                RefItemService.Marks.NONE);
        assertEquals(List.of("tokyo"),
                refItems.listItems(TestIds.refKindCode("work-location"), false, null,
                Page.ofRequest(null, null)).stream()
                .map(item -> item.code().value()).toList());
        assertEquals("invalid.kind",
                errorCodeOf(() -> refItems.createItem(TestIds.refKindCode("cost-center"), TestIds.anyRefItemCode("c1"),
                        new RefItemValues(TestIds.languageOf("en"), ItemNames.englishNames("C1"), null, null),
                        RefItemService.Marks.NONE)));
        assertEquals("ref_item.unit_category_kind",
                errorCodeOf(() -> refItems.createItem(TestIds.refKindCode("work-location"),
                        TestIds.anyRefItemCode("osaka"),
                        new RefItemValues(TestIds.languageOf("ja"), ItemNames.japaneseNames("大阪"), null, null),
                        new RefItemService.Marks(UnitCategory.LATERAL_UNIT, null))));

        // An attribute can point to the kind of the realm.
        AttributeDefinitionService definitions = new AttributeDefinitionService(definitionStore,
                new MemoryAttributeValueStore(), items, kinds::isKnown, OrgUnitAccess.ANY);
        AttributeDefinition workLocation = definitions.createDefinition(NewAttributeDefinition
                .ofTarget(AttributeDefinition.Target.ASSIGNMENT, "workLocation", AttributeDefinition.Type.REF_ITEM)
                .withRefKind(TestIds.refKindCode("work-location"))).definition();
        assertEquals(Map.of("workLocation", "tokyo"), definitions.checkAttributes(Target.ASSIGNMENT,
                Map.of("workLocation", "tokyo")));
        assertEquals("attribute.bad_value", errorCodeOf(() -> definitions.checkAttributes(Target.ASSIGNMENT,
                Map.of("workLocation", "osaka"))));
        assertEquals("invalid.choice",
                errorCodeOf(() -> definitions.createDefinition(NewAttributeDefinition
                        .ofTarget(AttributeDefinition.Target.ASSIGNMENT, "cost", AttributeDefinition.Type.REF_ITEM)
                        .withRefKind(TestIds.refKindCode("cost-center")))));

        assertEquals("ref_kind.in_use", errorCodeOf(() -> kinds.deleteKind(TestIds.refKindCode("work-location"))));
        refItems.deleteItem(refItems.listItems(TestIds.refKindCode("work-location"), true, null,
                Page.ofRequest(null, null)).getFirst()
                .id());
        // The definition still has the kind.
        FuhitoException used = assertThrows(FuhitoException.class,
                () -> kinds.deleteKind(TestIds.refKindCode("work-location")));
        assertEquals("ref_kind.in_use", used.errorCode());
        assertEquals(Map.of("code", "work-location", "target", "ASSIGNMENT", "name", "workLocation"),
                used.messageParams());
        definitions.deleteDefinition(workLocation.id(), false);
        kinds.deleteKind(TestIds.refKindCode("work-location"));
        assertFalse(kinds.isKnown(TestIds.refKindCode("work-location")));
    }

    @Test
    void aRenameGivesTheKindOtherNames() {
        kinds.createKind(TestIds.refKindCode("site"), TestIds.languageOf("ja"), japaneseNames("拠点"));

        RealmKindService.View renamed = kinds.renameKind(TestIds.refKindCode("site"), TestIds.languageOf("en"),
                Map.of(TestIds.languageOf("en"), new RefKindName("Site"), TestIds.languageOf("ja"),
                new RefKindName("拠点")));

        assertEquals(new Localized<>(TestIds.languageOf("en"), Map.of(TestIds.languageOf("en"), new RefKindName("Site"),
                TestIds.languageOf("ja"), new RefKindName("拠点"))), renamed.names());
        assertEquals(renamed, kinds.getKind(TestIds.refKindCode("site")));
        assertEquals("ref_kind.not_found",
                errorCodeOf(() -> kinds.renameKind(TestIds.refKindCode("nope"), TestIds.languageOf("ja"),
                japaneseNames("X"))));
        assertEquals("invalid.primary_language",
                errorCodeOf(() -> kinds.renameKind(TestIds.refKindCode("site"), TestIds.languageOf("en"),
                japaneseNames("拠点"))));
    }

    @Test
    void rejectsABadKind() {
        kinds.createKind(TestIds.refKindCode("site"), TestIds.languageOf("ja"), japaneseNames("拠点"));

        assertEquals("ref_kind.code_taken",
                errorCodeOf(() -> kinds.createKind(TestIds.refKindCode("site"), TestIds.languageOf("ja"),
                japaneseNames("拠点"))));
        assertEquals("ref_kind.code_taken",
                errorCodeOf(() -> kinds.createKind(TestIds.refKindCode("grade"), TestIds.languageOf("ja"),
                japaneseNames("等級"))));
        assertEquals("invalid.code",
                errorCodeOf(() -> kinds.createKind(TestIds.refKindCode("x".repeat(33)), TestIds.languageOf("ja"),
                japaneseNames("X"))));
        assertEquals("invalid.name",
                errorCodeOf(() -> kinds.createKind(TestIds.refKindCode("other"), TestIds.languageOf("ja"),
                japaneseNames(" "))));
        assertEquals("invalid.required",
                errorCodeOf(() -> kinds.createKind(TestIds.refKindCode("other"), null, japaneseNames("X"))));
        assertEquals("ref_kind.not_found", errorCodeOf(() -> kinds.deleteKind(TestIds.refKindCode("nope"))));
    }

    private static Map<Locale, RefKindName> japaneseNames(String name) {
        return Map.of(TestIds.languageOf("ja"), new RefKindName(name));
    }
}
