package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;

/** The values of an import row of a person that a test gives by name. */
record ImportPersonRowBuilder(
        String externalId,
        String username,
        String userId,
        String primaryLanguage,
        Map<String, PersonName> names,
        Map<String, Object> attributes,
        PersonId id) {

    ImportPersonRowBuilder withExternalId(String value) {
        return new ImportPersonRowBuilder(value, username, userId, primaryLanguage, names, attributes, id);
    }

    ImportPersonRowBuilder withUsername(String value) {
        return new ImportPersonRowBuilder(externalId, value, userId, primaryLanguage, names, attributes, id);
    }

    ImportPersonRowBuilder withUserId(String value) {
        return new ImportPersonRowBuilder(externalId, username, value, primaryLanguage, names, attributes, id);
    }

    ImportPersonRowBuilder withPrimaryLanguage(String value) {
        return new ImportPersonRowBuilder(externalId, username, userId, value, names, attributes, id);
    }

    ImportPersonRowBuilder withNames(Map<String, PersonName> value) {
        return new ImportPersonRowBuilder(externalId, username, userId, primaryLanguage, value, attributes, id);
    }

    ImportPersonRowBuilder withAttributes(Map<String, Object> value) {
        return new ImportPersonRowBuilder(externalId, username, userId, primaryLanguage, names, value, id);
    }

    ImportPersonRowBuilder withId(PersonId value) {
        return new ImportPersonRowBuilder(externalId, username, userId, primaryLanguage, names, attributes, value);
    }

    ImportPersonRow toRow() {
        return new ImportPersonRow(null, externalId, username, userId, primaryLanguage, names, attributes, id,
                Set.of());
    }
}
