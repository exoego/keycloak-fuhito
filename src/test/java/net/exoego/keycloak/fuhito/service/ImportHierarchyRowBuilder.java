package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import net.exoego.keycloak.fuhito.domain.HierarchyId;

/** The values of an import row of a hierarchy that a test gives by name. */
record ImportHierarchyRowBuilder(
        HierarchyId id,
        String externalId,
        String code,
        String name) {

    ImportHierarchyRowBuilder withId(HierarchyId value) {
        return new ImportHierarchyRowBuilder(value, externalId, code, name);
    }

    ImportHierarchyRowBuilder withExternalId(String value) {
        return new ImportHierarchyRowBuilder(id, value, code, name);
    }

    ImportHierarchyRowBuilder withCode(String value) {
        return new ImportHierarchyRowBuilder(id, externalId, value, name);
    }

    ImportHierarchyRowBuilder withName(String value) {
        return new ImportHierarchyRowBuilder(id, externalId, code, value);
    }

    ImportHierarchyRow toRow() {
        return new ImportHierarchyRow(id, null, externalId, code, name, Set.of());
    }
}
