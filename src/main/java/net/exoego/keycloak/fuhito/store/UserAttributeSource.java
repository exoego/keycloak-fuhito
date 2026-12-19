package net.exoego.keycloak.fuhito.store;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.UserId;

/**
 * The user attributes that an identity provider fills, for example over SCIM, and the settings of the realm
 * for reading them.
 */
public interface UserAttributeSource {

    /**
     * The settings of the realm.
     *
     * @param enabled true when the realm turned the sync on
     * @param department the name of the user attribute with the department
     * @param title the name of the user attribute with the title
     * @param manager the name of the user attribute with the user ID of the manager
     * @param employeeNumber the name of the user attribute with the staff number
     * @param employerCode the code of the org unit that employs the people of the sync, or null when the realm
     *        has one legal entity
     */
    record Settings(boolean enabled, String department, String title, String manager, String employeeNumber,
            String employerCode) {

        /**
         * Makes settings that name no employer.
         *
         * @param enabled true when the realm turned the sync on
         * @param department the name of the user attribute with the department
         * @param title the name of the user attribute with the title
         * @param manager the name of the user attribute with the user ID of the manager
         * @param employeeNumber the name of the user attribute with the staff number
         */
        public Settings(boolean enabled, String department, String title, String manager, String employeeNumber) {
            this(enabled, department, title, manager, employeeNumber, null);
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
