package net.exoego.keycloak.fuhito.service;

import java.util.Arrays;

import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.store.AttributeDefinitionStore;
import net.exoego.keycloak.fuhito.store.AttributeValueStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;

/**
 * The definitions of attributes in a realm that has only the fixed kinds.
 */
final class FixedKindDefinitions {

    private FixedKindDefinitions() {
    }

    static AttributeDefinitionService newService(AttributeDefinitionStore store, AttributeValueStore values,
            RefItemStore refItems) {
        return new AttributeDefinitionService(store, values, refItems,
                code -> Arrays.stream(RefKind.values()).anyMatch(code::isCodeOf), OrgUnitAccess.ANY);
    }
}
