package net.exoego.keycloak.fuhito.jpa;

import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.RefItemId;

/**
 * Takes the IDs that the rows of the database hold as text.
 */
final class StoredIds {

    private StoredIds() {
    }

    /**
     * Takes the ID of a change order.
     *
     * @param text the text of the ID, or null
     * @return the ID, or null for no text
     */
    static ChangeOrderId changeOrderId(String text) {
        return ExtensionId.ofText(text, ChangeOrderId::new);
    }

    /**
     * Takes the ID of a reference item.
     *
     * @param text the text of the ID, or null
     * @return the ID, or null for no text
     */
    static RefItemId refItemId(String text) {
        return ExtensionId.ofText(text, RefItemId::new);
    }
}
