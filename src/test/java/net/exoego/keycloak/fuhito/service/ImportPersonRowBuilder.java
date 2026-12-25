package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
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
        PersonId id,
        LocalDate validFrom) {

    ImportPersonRowBuilder withExternalId(String value) {
        return new ImportPersonRowBuilder(value, username, userId, primaryLanguage, names, attributes, id, validFrom);
    }

    ImportPersonRowBuilder withUsername(String value) {
        return new ImportPersonRowBuilder(externalId, value, userId, primaryLanguage, names, attributes, id, validFrom);
    }

    ImportPersonRowBuilder withUserId(String value) {
        return new ImportPersonRowBuilder(externalId, username, value, primaryLanguage, names, attributes, id,
                validFrom);
    }

    ImportPersonRowBuilder withPrimaryLanguage(String value) {
        return new ImportPersonRowBuilder(externalId, username, userId, value, names, attributes, id, validFrom);
    }

    ImportPersonRowBuilder withNames(Map<String, PersonName> value) {
        return new ImportPersonRowBuilder(externalId, username, userId, primaryLanguage, value, attributes, id,
                validFrom);
    }

    ImportPersonRowBuilder withAttributes(Map<String, Object> value) {
        return new ImportPersonRowBuilder(externalId, username, userId, primaryLanguage, names, value, id, validFrom);
    }

    ImportPersonRowBuilder withId(PersonId value) {
        return new ImportPersonRowBuilder(externalId, username, userId, primaryLanguage, names, attributes, value,
                validFrom);
    }

    ImportPersonRowBuilder withValidFrom(LocalDate value) {
        return new ImportPersonRowBuilder(externalId, username, userId, primaryLanguage, names, attributes, id, value);
    }

    ImportPersonRow toRow() {
        return new ImportPersonRow(null, externalId, username, userId, primaryLanguage, names, attributes, id,
                validFrom, Set.of());
    }
}
