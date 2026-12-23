package net.exoego.keycloak.fuhito.keycloak;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * A field of an entry in the claim of the assignments.
 */
enum AssignmentField {

    ASSIGNMENT_ID("assignmentId"),
    ORG_UNIT_ID("orgUnitId"),
    ORG_UNIT_NAME("orgUnitName"),
    ORG_UNIT_PATH("orgUnitPath"),
    ORG_UNIT_CODE("orgUnitCode"),
    UNIT_TYPE("unitType"),
    UNIT_CATEGORY("unitCategory"),
    JOB_TITLE("jobTitle"),
    OCCUPATION("occupation"),
    KIND("kind"),
    EFFECTIVE_WORK_LOCATION("effectiveWorkLocation"),
    EFFECTIVE_COST_CENTER("effectiveCostCenter"),
    ORGANIZATION("organization"),
    HEAD("head"),
    PRIMARY("primary"),
    STAFF_NUMBER("staffNumber"),
    STATUS("status");

    private final String claimKey;

    AssignmentField(String claimKey) {
        this.claimKey = claimKey;
    }

    /**
     * Returns the key of the field in an entry.
     *
     * @return the key
     */
    String claimKey() {
        return claimKey;
    }

    /**
     * Finds the field with a key.
     *
     * @param claimKey the key
     * @return the field, or empty when no field has the key
     */
    static Optional<AssignmentField> withKey(String claimKey) {
        return Arrays.stream(values()).filter(field -> field.claimKey.equals(claimKey)).findFirst();
    }

    /**
     * Lists the keys of all fields.
     *
     * @return the keys
     */
    static List<String> allKeys() {
        return Arrays.stream(values()).map(AssignmentField::claimKey).toList();
    }
}
