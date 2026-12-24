package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import net.exoego.keycloak.fuhito.domain.AnyResourceId;

/** The values of an import row of an external ID that a test gives by name. */
record ImportExternalIdRowBuilder(
        String resourceType,
        AnyResourceId resourceId,
        String source,
        String externalId) {

    ImportExternalIdRowBuilder withResourceType(String value) {
        return new ImportExternalIdRowBuilder(value, resourceId, source, externalId);
    }

    ImportExternalIdRowBuilder withResourceId(AnyResourceId value) {
        return new ImportExternalIdRowBuilder(resourceType, value, source, externalId);
    }

    ImportExternalIdRowBuilder withSource(String value) {
        return new ImportExternalIdRowBuilder(resourceType, resourceId, value, externalId);
    }

    ImportExternalIdRowBuilder withExternalId(String value) {
        return new ImportExternalIdRowBuilder(resourceType, resourceId, source, value);
    }

    ImportExternalIdRow toRow() {
        return new ImportExternalIdRow(resourceType, resourceId, source, externalId, Set.of());
    }
}
