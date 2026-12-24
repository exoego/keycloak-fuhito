package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefItemName;

/** The values of an import row of a reference item that a test gives by name. */
record ImportRefItemRowBuilder(
        RefItemId id,
        String externalId,
        String kind,
        String code,
        String primaryLanguage,
        Map<String, RefItemName> names,
        Integer displayOrder,
        Map<String, Object> attributes,
        Boolean active,
        String unitCategory,
        LocalDate validFrom) {

    ImportRefItemRowBuilder withId(RefItemId value) {
        return new ImportRefItemRowBuilder(value, externalId, kind, code, primaryLanguage, names, displayOrder,
                attributes, active, unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withExternalId(String value) {
        return new ImportRefItemRowBuilder(id, value, kind, code, primaryLanguage, names, displayOrder, attributes,
                active, unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withKind(String value) {
        return new ImportRefItemRowBuilder(id, externalId, value, code, primaryLanguage, names, displayOrder,
                attributes, active, unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withCode(String value) {
        return new ImportRefItemRowBuilder(id, externalId, kind, value, primaryLanguage, names, displayOrder,
                attributes, active, unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withPrimaryLanguage(String value) {
        return new ImportRefItemRowBuilder(id, externalId, kind, code, value, names, displayOrder, attributes, active,
                unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withNames(Map<String, RefItemName> value) {
        return new ImportRefItemRowBuilder(id, externalId, kind, code, primaryLanguage, value, displayOrder, attributes,
                active, unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withDisplayOrder(Integer value) {
        return new ImportRefItemRowBuilder(id, externalId, kind, code, primaryLanguage, names, value, attributes,
                active, unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withAttributes(Map<String, Object> value) {
        return new ImportRefItemRowBuilder(id, externalId, kind, code, primaryLanguage, names, displayOrder, value,
                active, unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withActive(Boolean value) {
        return new ImportRefItemRowBuilder(id, externalId, kind, code, primaryLanguage, names, displayOrder, attributes,
                value, unitCategory, validFrom);
    }

    ImportRefItemRowBuilder withUnitCategory(String value) {
        return new ImportRefItemRowBuilder(id, externalId, kind, code, primaryLanguage, names, displayOrder, attributes,
                active, value, validFrom);
    }

    ImportRefItemRowBuilder withValidFrom(LocalDate value) {
        return new ImportRefItemRowBuilder(id, externalId, kind, code, primaryLanguage, names, displayOrder, attributes,
                active, unitCategory, value);
    }

    ImportRefItemRow toRow() {
        return new ImportRefItemRow(id, null, externalId, kind, code, primaryLanguage, names, displayOrder, attributes,
                active, unitCategory, null, validFrom, Set.of());
    }
}
