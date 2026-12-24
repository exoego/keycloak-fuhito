package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.QualificationId;

/** The values of an import row of a qualification that a test gives by name. */
record ImportQualificationRowBuilder(
        QualificationId id,
        String externalId,
        String personExternalId,
        PersonId personId,
        String username,
        String kind,
        String number,
        LocalDate validFrom,
        LocalDate validTo) {

    ImportQualificationRowBuilder withId(QualificationId value) {
        return new ImportQualificationRowBuilder(value, externalId, personExternalId, personId, username, kind, number,
                validFrom, validTo);
    }

    ImportQualificationRowBuilder withExternalId(String value) {
        return new ImportQualificationRowBuilder(id, value, personExternalId, personId, username, kind, number,
                validFrom, validTo);
    }

    ImportQualificationRowBuilder withPersonExternalId(String value) {
        return new ImportQualificationRowBuilder(id, externalId, value, personId, username, kind, number, validFrom,
                validTo);
    }

    ImportQualificationRowBuilder withPersonId(PersonId value) {
        return new ImportQualificationRowBuilder(id, externalId, personExternalId, value, username, kind, number,
                validFrom, validTo);
    }

    ImportQualificationRowBuilder withUsername(String value) {
        return new ImportQualificationRowBuilder(id, externalId, personExternalId, personId, value, kind, number,
                validFrom, validTo);
    }

    ImportQualificationRowBuilder withKind(String value) {
        return new ImportQualificationRowBuilder(id, externalId, personExternalId, personId, username, value, number,
                validFrom, validTo);
    }

    ImportQualificationRowBuilder withNumber(String value) {
        return new ImportQualificationRowBuilder(id, externalId, personExternalId, personId, username, kind, value,
                validFrom, validTo);
    }

    ImportQualificationRowBuilder withValidFrom(LocalDate value) {
        return new ImportQualificationRowBuilder(id, externalId, personExternalId, personId, username, kind, number,
                value, validTo);
    }

    ImportQualificationRowBuilder withValidTo(LocalDate value) {
        return new ImportQualificationRowBuilder(id, externalId, personExternalId, personId, username, kind, number,
                validFrom, value);
    }

    ImportQualificationRow toRow() {
        return new ImportQualificationRow(id, null, externalId, personExternalId, personId, username, kind, number,
                validFrom, validTo, null, Set.of());
    }
}
