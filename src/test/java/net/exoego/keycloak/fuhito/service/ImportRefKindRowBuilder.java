package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.RefKindId;
import net.exoego.keycloak.fuhito.domain.RefKindName;

/** The values of an import row of a reference kind that a test gives by name. */
record ImportRefKindRowBuilder(
        RefKindId id,
        String source,
        String externalId,
        String code,
        String primaryLanguage,
        Map<String, RefKindName> names) {

    ImportRefKindRowBuilder withId(RefKindId value) {
        return new ImportRefKindRowBuilder(value, source, externalId, code, primaryLanguage, names);
    }

    ImportRefKindRowBuilder withSource(String value) {
        return new ImportRefKindRowBuilder(id, value, externalId, code, primaryLanguage, names);
    }

    ImportRefKindRowBuilder withExternalId(String value) {
        return new ImportRefKindRowBuilder(id, source, value, code, primaryLanguage, names);
    }

    ImportRefKindRowBuilder withCode(String value) {
        return new ImportRefKindRowBuilder(id, source, externalId, value, primaryLanguage, names);
    }

    ImportRefKindRowBuilder withPrimaryLanguage(String value) {
        return new ImportRefKindRowBuilder(id, source, externalId, code, value, names);
    }

    ImportRefKindRowBuilder withNames(Map<String, RefKindName> value) {
        return new ImportRefKindRowBuilder(id, source, externalId, code, primaryLanguage, value);
    }

    ImportRefKindRow toRow() {
        return new ImportRefKindRow(id, source, externalId, code, primaryLanguage, names, Set.of());
    }
}
