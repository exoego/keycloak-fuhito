package net.exoego.keycloak.fuhito.domain;

import java.util.UUID;
import java.util.function.Function;

/**
 * The ID of something that the extension makes. The extension gives a new one the text of a random UUID in lower
 * case, and takes no ID in another form. Each kind has its own type, so that a caller cannot pass the ID of one kind
 * for another.
 */
public sealed interface ExtensionId permits AnyResourceId, AssignmentId, AssignmentRowId, AttributeDefinitionId,
        ChangeOrderId, EmploymentId, EmploymentTermsId, ExternalIdRowId, HierarchyId, OrgUnitId, OrgUnitLinkId,
        OrgUnitSuccessionId, OrgUnitVersionId, PeriodOfServiceId, PersonId, QualificationId, RefItemId, RefItemPeriodId,
        RefKindId, ReportingLineId, UnitRoleId {

    /**
     * Returns the text of the ID.
     *
     * @return the text of a UUID in lower case
     */
    // sloplint-allow(custom/one-word-method): a record of an ID implements it with its component
    String value();

    /**
     * Returns the text of an ID that may be missing.
     *
     * @param id the ID, or null
     * @return its text, or null for no ID
     */
    static String textOf(ExtensionId id) {
        return id == null ? null : id.value();
    }

    /**
     * Takes the text of an ID that may be missing.
     *
     * @param text the text of a UUID in lower case, or null
     * @param kind the constructor of the type of the ID
     * @param <T> the type of the ID
     * @return the ID, or null for no text
     * @throws IllegalArgumentException when the text has another form
     */
    static <T extends ExtensionId> T ofText(String text, Function<String, T> kind) {
        return text == null ? null : kind.apply(text);
    }

    /**
     * Makes a new ID from a random UUID.
     *
     * @param kind the constructor of the type of the ID
     * @param <T> the type of the ID
     * @return the new ID
     */
    static <T extends ExtensionId> T randomId(Function<String, T> kind) {
        return kind.apply(UUID.randomUUID().toString());
    }

    /**
     * Tells whether a text has the form of an ID that the extension makes. Java would also read {@code 1-2-3-4-5}
     * and a UUID in upper case as a UUID.
     *
     * @param text the text
     * @return whether it is the text of a UUID in lower case
     */
    static boolean hasForm(String text) {
        if (text.length() != 36) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean dash = i == 8 || i == 13 || i == 18 || i == 23;
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (dash ? c != '-' : !hex) {
                return false;
            }
        }
        return true;
    }

    /**
     * Requires the form of an ID that the extension makes.
     *
     * @param text the text
     * @throws IllegalArgumentException when the text has another form
     */
    static void requireForm(String text) {
        if (!hasForm(text)) {
            throw new IllegalArgumentException("Not the text of a UUID in lower case: " + text);
        }
    }
}
