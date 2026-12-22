package net.exoego.keycloak.fuhito.store;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * The user attributes that an identity provider fills, for example over SCIM, and the settings of the realm
 * for reading them.
 */
public interface UserAttributeSource {

    /**
     * What the sync reads from a user attribute.
     */
    enum SyncField {
        /** The department, which names an org unit. */
        DEPARTMENT("department"),
        /** The title, which names a job title. */
        TITLE("title"),
        /** The user ID of the manager. */
        MANAGER("manager"),
        /** The staff number. */
        EMPLOYEE_NUMBER("employeeNumber");

        private final String settingName;

        SyncField(String settingName) {
            this.settingName = settingName;
        }

        /**
         * Gives the name of the field in the settings of the realm. A user attribute has it too when the realm names
         * no other.
         *
         * @return the name
         */
        public String settingName() {
            return settingName;
        }
    }

    /**
     * The settings of the realm.
     *
     * @param enabled true when the realm turned the sync on
     * @param attributeNames the name of the user attribute of every field
     * @param employerCode the code of the org unit that employs the people of the sync, or null when the realm
     *        has one legal entity
     */
    record Settings(boolean enabled, Map<SyncField, String> attributeNames, String employerCode) {

        /**
         * Takes the settings.
         *
         * @throws IllegalArgumentException when a field has no attribute
         */
        public Settings {
            attributeNames = Map.copyOf(attributeNames);
            if (attributeNames.size() < SyncField.values().length) {
                throw new IllegalArgumentException("Each field needs the name of an attribute");
            }
        }

        /**
         * Makes the settings with the attribute of each field.
         *
         * @param enabled true when the realm turned the sync on
         * @param attributeOf gives the name of the user attribute of a field
         * @param employerCode the code of the org unit that employs the people of the sync, or null
         * @return the settings
         */
        public static Settings ofEachField(boolean enabled, Function<SyncField, String> attributeOf,
                String employerCode) {
            return new Settings(enabled, Arrays.stream(SyncField.values())
                    .collect(Collectors.toMap(Function.identity(), attributeOf)), employerCode);
        }
    }

    /**
     * The values of one user. A missing or blank attribute is null.
     *
     * @param userId the ID of the user
     * @param department the department
     * @param title the title
     * @param managerUserId the user ID of the manager
     * @param employeeNumber the staff number
     */
    record Values(UserId userId, String department, String title, UserId managerUserId, String employeeNumber) {
    }

    /**
     * Returns the settings of the realm.
     *
     * @return the settings
     */
    Settings syncSettings();

    /**
     * Lists the attributes of the settings that a user may change on their own.
     *
     * @param settings the names of the attributes to check
     * @return the names of such attributes, in order of name
     */
    List<String> editableByUsers(Settings settings);

    /**
     * Lists the users of the realm that have a department.
     *
     * @param settings the names of the attributes to read
     * @return the values of each such user
     */
    List<Values> usersWithDepartment(Settings settings);

    /**
     * Tells which IDs name users of the realm in the tables of Keycloak, in one read.
     * A user that only a user storage provider holds is not in them.
     *
     * @param userIds the IDs to look for
     * @return the IDs that name users
     */
    Set<UserId> usersAmong(Collection<UserId> userIds);
}
