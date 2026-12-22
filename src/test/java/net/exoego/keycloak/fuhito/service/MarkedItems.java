package net.exoego.keycloak.fuhito.service;

import java.util.Map;

import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.UnitCategory;

/**
 * Makes an active item with one mark and an English name, for a test.
 */
final class MarkedItems {

    private MarkedItems() {
    }

    static RefItem legalEntityType(RefItemId id, String code, String name) {
        return typeOf(id, code, name, UnitCategory.LEGAL_ENTITY);
    }

    static RefItem lateralType(RefItemId id, String code, String name) {
        return typeOf(id, code, name, UnitCategory.LATERAL_UNIT);
    }

    static RefItem rollupType(RefItemId id, String code, String name) {
        return typeOf(id, code, name, UnitCategory.ROLLUP_UNIT);
    }

    static RefItem actingHeadKind(RefItemId id, String code, String name) {
        return markedItem(id, RefKind.ASSIGNMENT_KIND, code, name, true, null);
    }

    static RefItem typeOf(RefItemId id, String code, String name, UnitCategory unitCategory) {
        return markedItem(id, RefKind.UNIT_TYPE, code, name, false, unitCategory);
    }

    private static RefItem markedItem(RefItemId id, RefKind kind, String code, String name, boolean actingHead,
            UnitCategory unitCategory) {
        return new RefItem(id, TestIds.refKindCode(kind.name()), TestIds.anyRefItemCode(code),
                ItemNames.localizedEnglish(name), 0, Map.of(), true, actingHead, unitCategory, 1, null, null);
    }
}
