package net.exoego.keycloak.fuhito.jpa;

import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.UserId;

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
     * Takes the ID of an org unit.
     *
     * @param text the text of the ID, or null
     * @return the ID, or null for no text
     */
    static OrgUnitId orgUnitId(String text) {
        return ExtensionId.ofText(text, OrgUnitId::new);
    }

    /**
     * Takes the ID of a period of service.
     *
     * @param text the text of the ID, or null
     * @return the ID, or null for no text
     */
    static PeriodOfServiceId periodOfServiceId(String text) {
        return ExtensionId.ofText(text, PeriodOfServiceId::new);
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

    /**
     * Takes the ID of a reporting line.
     *
     * @param text the text of the ID, or null
     * @return the ID, or null for no text
     */
    static ReportingLineId reportingLineId(String text) {
        return ExtensionId.ofText(text, ReportingLineId::new);
    }

    /**
     * Reads the ID of a user that may be missing.
     *
     * @param text the text of the ID, or null
     * @return the ID, or null for no text
     */
    static UserId userId(String text) {
        return KeycloakId.ofText(text, UserId::new);
    }
}
