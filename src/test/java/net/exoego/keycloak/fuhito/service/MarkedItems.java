package net.exoego.keycloak.fuhito.service;

import java.util.Map;

import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefKind;

/**
 * Makes an active item with one mark and an English name, for a test.
 */
final class MarkedItems {

    private MarkedItems() {
    }

    static RefItem legalEntityType(String id, String code, String name) {
        return markedItem(id, RefKind.UNIT_TYPE, code, name, true, false, false, false);
    }

    static RefItem lateralType(String id, String code, String name) {
        return markedItem(id, RefKind.UNIT_TYPE, code, name, false, false, true, false);
    }

    static RefItem rollupType(String id, String code, String name) {
        return markedItem(id, RefKind.UNIT_TYPE, code, name, false, false, false, true);
    }

    static RefItem actingHeadKind(String id, String code, String name) {
        return markedItem(id, RefKind.ASSIGNMENT_KIND, code, name, false, true, false, false);
    }

    static RefItem markedItem(String id, RefKind kind, String code, String name, boolean legalEntity,
            boolean actingHead, boolean lateral, boolean rollup) {
        return new RefItem(id, kind.name(), code, ItemNames.localizedEnglish(name), 0, Map.of(), true, legalEntity,
                actingHead, lateral, rollup, 1, null, null);
    }
}
