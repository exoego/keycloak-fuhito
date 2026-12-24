package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import net.exoego.keycloak.fuhito.domain.ChangeOrderId;

/** The values of an import row of a change order that a test gives by name. */
record ImportChangeOrderRowBuilder(
        ChangeOrderId id,
        String externalId,
        String number,
        String title,
        String approverUserId,
        String approverUsername,
        String externalReference) {

    ImportChangeOrderRowBuilder withId(ChangeOrderId value) {
        return new ImportChangeOrderRowBuilder(value, externalId, number, title, approverUserId, approverUsername,
                externalReference);
    }

    ImportChangeOrderRowBuilder withExternalId(String value) {
        return new ImportChangeOrderRowBuilder(id, value, number, title, approverUserId, approverUsername,
                externalReference);
    }

    ImportChangeOrderRowBuilder withNumber(String value) {
        return new ImportChangeOrderRowBuilder(id, externalId, value, title, approverUserId, approverUsername,
                externalReference);
    }

    ImportChangeOrderRowBuilder withTitle(String value) {
        return new ImportChangeOrderRowBuilder(id, externalId, number, value, approverUserId, approverUsername,
                externalReference);
    }

    ImportChangeOrderRowBuilder withApproverUserId(String value) {
        return new ImportChangeOrderRowBuilder(id, externalId, number, title, value, approverUsername,
                externalReference);
    }

    ImportChangeOrderRowBuilder withApproverUsername(String value) {
        return new ImportChangeOrderRowBuilder(id, externalId, number, title, approverUserId, value, externalReference);
    }

    ImportChangeOrderRowBuilder withExternalReference(String value) {
        return new ImportChangeOrderRowBuilder(id, externalId, number, title, approverUserId, approverUsername, value);
    }

    ImportChangeOrderRow toRow() {
        return new ImportChangeOrderRow(id, null, externalId, number, null, title, null, null, null, approverUserId,
                approverUsername, null, null, externalReference, null, null, Set.of());
    }
}
