package net.exoego.keycloak.fuhito.keycloak;

import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;

/**
 * Builds one name from the first name and the last name that Keycloak keeps for a user.
 */
final class UserNames {

    /**
     * The realm attribute that says which part comes first.
     */
    static final String ORDER_ATTRIBUTE = "fuhito.nameOrder";

    // In Japan and some other countries the family name comes first.
    private static final String FAMILY_FIRST = "family-first";

    private UserNames() {
    }

    static String fullName(String firstName, String lastName, String order) {
        Stream<String> parts = familyFirst(order) ? Stream.of(lastName, firstName) : Stream.of(firstName, lastName);
        return parts.filter(part -> part != null && !part.isBlank())
                .map(String::strip)
                .collect(Collectors.joining(" "));
    }

    // sloplint-allow(slop/passthrough-wrapper): the value of the attribute stays private
    static boolean familyFirst(String order) {
        return FAMILY_FIRST.equals(order);
    }

    static String fullName(RealmModel realm, UserModel user) {
        return user == null ? ""
                : fullName(user.getFirstName(), user.getLastName(), realm.getAttribute(ORDER_ATTRIBUTE));
    }
}
