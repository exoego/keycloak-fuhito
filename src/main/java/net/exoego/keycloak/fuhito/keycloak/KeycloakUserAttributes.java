package net.exoego.keycloak.fuhito.keycloak;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.jpa.UserAttributeValues;
import net.exoego.keycloak.fuhito.store.UserAttributeSource;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.representations.userprofile.config.UPAttribute;
import org.keycloak.representations.userprofile.config.UPAttributePermissions;
import org.keycloak.representations.userprofile.config.UPConfig;
import org.keycloak.representations.userprofile.config.UPConfig.UnmanagedAttributePolicy;
import org.keycloak.userprofile.UserProfileProvider;
import org.keycloak.userprofile.config.UPConfigUtils;

/**
 * Reads the settings of the sync from realm attributes, and the values from user attributes.
 */
final class KeycloakUserAttributes implements UserAttributeSource {

    private static final String PREFIX = "fuhito.sync.";

    private final KeycloakSession session;
    private final RealmModel realm;

    KeycloakUserAttributes(KeycloakSession session, RealmModel realm) {
        this.session = session;
        this.realm = realm;
    }

    @Override
    public Settings syncSettings() {
        return Settings.ofEachField(realm.getAttribute(PREFIX + "enabled", false), this::attributeName,
                employerCode());
    }

    private String employerCode() {
        String configured = realm.getAttribute(PREFIX + "employer");
        return configured == null || configured.isBlank() ? null : configured.strip();
    }

    private String attributeName(SyncField field) {
        String configured = realm.getAttribute(PREFIX + "attribute." + field.settingName());
        return configured == null || configured.isBlank() ? field.settingName() : configured;
    }

    @Override
    public List<String> editableByUsers(Settings settings) {
        UPConfig profile = session.getProvider(UserProfileProvider.class).getConfiguration();
        return attributeNames(settings).stream().filter(name -> editableByUsers(profile, name)).sorted().toList();
    }

    private static boolean editableByUsers(UPConfig profile, String name) {
        UPAttribute attribute = profile.getAttribute(name);
        if (attribute == null) {
            return profile.getUnmanagedAttributePolicy() == UnmanagedAttributePolicy.ENABLED;
        }
        UPAttributePermissions permissions = attribute.getPermissions();
        return permissions != null && permissions.getEdit().contains(UPConfigUtils.ROLE_USER);
    }

    // Two fields can read one attribute.
    private static Set<String> attributeNames(Settings settings) {
        return new HashSet<>(settings.attributeNames().values());
    }

    @Override
    public List<Values> usersWithDepartment(Settings settings) {
        EntityManager em = session.getProvider(JpaConnectionProvider.class).getEntityManager();
        Map<SyncField, String> attributes = settings.attributeNames();
        List<Values> result = new ArrayList<>();
        Set<String> names = attributeNames(settings);
        UserAttributeValues.ofRealm(em, new RealmId(realm.getId()), names).forEach((userId, values) -> {
            String department = nonBlankValue(values, attributes.get(SyncField.DEPARTMENT));
            if (department != null) {
                result.add(new Values(new UserId(userId), department,
                        nonBlankValue(values, attributes.get(SyncField.TITLE)),
                        KeycloakId.ofText(nonBlankValue(values, attributes.get(SyncField.MANAGER)), UserId::new),
                        nonBlankValue(values, attributes.get(SyncField.EMPLOYEE_NUMBER))));
            }
        });
        return result;
    }

    @Override
    public Set<UserId> usersAmong(Collection<UserId> userIds) {
        return UserAttributeValues.usersAmong(session.getProvider(JpaConnectionProvider.class).getEntityManager(),
                new RealmId(realm.getId()), userIds);
    }

    private static String nonBlankValue(Map<String, String> values, String attribute) {
        String value = values.get(attribute);
        // Keycloak itself stores no value of only spaces. Another writer to its tables can.
        return value == null || value.isBlank() ? null : value.strip();
    }
}
