package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;

/** The values of an import row of an attribute definition that a test gives by name. */
record ImportAttributeDefinitionRowBuilder(
        AttributeDefinitionId id,
        String externalId,
        String target,
        String name,
        String type,
        String refKind,
        Boolean required) {

    ImportAttributeDefinitionRowBuilder withId(AttributeDefinitionId value) {
        return new ImportAttributeDefinitionRowBuilder(value, externalId, target, name, type, refKind, required);
    }

    ImportAttributeDefinitionRowBuilder withExternalId(String value) {
        return new ImportAttributeDefinitionRowBuilder(id, value, target, name, type, refKind, required);
    }

    ImportAttributeDefinitionRowBuilder withTarget(String value) {
        return new ImportAttributeDefinitionRowBuilder(id, externalId, value, name, type, refKind, required);
    }

    ImportAttributeDefinitionRowBuilder withName(String value) {
        return new ImportAttributeDefinitionRowBuilder(id, externalId, target, value, type, refKind, required);
    }

    ImportAttributeDefinitionRowBuilder withType(String value) {
        return new ImportAttributeDefinitionRowBuilder(id, externalId, target, name, value, refKind, required);
    }

    ImportAttributeDefinitionRowBuilder withRefKind(String value) {
        return new ImportAttributeDefinitionRowBuilder(id, externalId, target, name, type, value, required);
    }

    ImportAttributeDefinitionRowBuilder withRequired(Boolean value) {
        return new ImportAttributeDefinitionRowBuilder(id, externalId, target, name, type, refKind, value);
    }

    ImportAttributeDefinitionRow toRow() {
        return new ImportAttributeDefinitionRow(id, null, externalId, target, name, type, refKind, null, required, null,
                Set.of());
    }
}
