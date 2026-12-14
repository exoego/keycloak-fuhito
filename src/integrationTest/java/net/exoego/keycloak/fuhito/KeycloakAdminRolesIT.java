package net.exoego.keycloak.fuhito;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.RolesResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.PartialImportRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.RolesRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * What the admin roles of Keycloak let their holder do to the roles of the extension. The docs say the same.
 */
class KeycloakAdminRolesIT {

    private static final String MANAGEMENT = "realm-management";

    private static TestRealm realm;
    private static RealmResource ofMaster;
    private static RealmResource ofClients;
    private static RealmResource ofRealm;
    private static String management;

    @BeforeAll
    static void createAdministrators() {
        realm = TestRealm.newRealm("admin-roles");
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        ofMaster = admin.realm(realm.name);
        ofClients = PermissionsIT.loginWithRoles(admin, realm.name, MANAGEMENT, "clients-admin", "manage-clients")
                .realm(realm.name);
        ofRealm = PermissionsIT.loginWithRoles(admin, realm.name, MANAGEMENT, "settings-admin", "manage-realm")
                .realm(realm.name);
        management = ofMaster.clients().findByClientId(MANAGEMENT).getFirst().getId();
    }

    @AfterAll
    static void removeRealm() {
        realm.removeRealm();
    }

    private static RolesResource extensionRoles(RealmResource caller) {
        return caller.clients().get(management).roles();
    }

    private static RoleRepresentation roleNamed(String name) {
        RoleRepresentation role = new RoleRepresentation();
        role.setName(name);
        return role;
    }

    private static List<String> compositesOf(RolesResource roles, String role) {
        return roles.get(role).getRoleComposites().stream().map(RoleRepresentation::getName).sorted().toList();
    }

    private static PartialImportRepresentation partialImportOf(String ifExists, RolesRepresentation roles) {
        var partial = new PartialImportRepresentation();
        partial.setIfResourceExists(ifExists);
        partial.setRoles(roles);
        return partial;
    }

    // A role that contains fuhito-erase of realm-management.
    private static RoleRepresentation withErase(String name) {
        var contains = new RoleRepresentation.Composites();
        contains.setClient(Map.of(MANAGEMENT, List.of("fuhito-erase")));
        RoleRepresentation role = roleNamed(name);
        role.setComposite(true);
        role.setComposites(contains);
        return role;
    }

    @Test
    void theEndpointsOfRolesChangeNoRoleOfTheExtension() {
        RoleRepresentation erase = extensionRoles(ofMaster).get("fuhito-erase").toRepresentation();
        // An administrator of the master realm is refused too.
        for (RealmResource caller : List.of(ofMaster, ofClients, ofRealm)) {
            RolesResource roles = extensionRoles(caller);
            RoleRepresentation changed = extensionRoles(ofMaster).get("fuhito-manage").toRepresentation();
            changed.setDescription("changed");

            assertThrows(ForbiddenException.class, () -> roles.get("fuhito-manage").update(changed));
            assertThrows(ForbiddenException.class, () -> roles.get("fuhito-manage").addComposites(List.of(erase)));
            assertThrows(ForbiddenException.class, () -> roles.get("fuhito-manage").deleteComposites(List.of(
                    extensionRoles(ofMaster).get("fuhito-view-people").toRepresentation())));
            assertThrows(ForbiddenException.class, () -> roles.deleteRole("fuhito-view-structure"));
            assertThrows(ForbiddenException.class, () -> roles.create(roleNamed("fuhito-other")));
        }
        assertEquals(List.of("fuhito-view-people"), compositesOf(extensionRoles(ofMaster), "fuhito-manage"));
    }

    @Test
    void aHolderOfManageClientsMakesARoleOfAClientContainARoleOfTheExtension() {
        var client = new ClientRepresentation();
        client.setClientId("other-app");
        String id;
        try (Response created = ofClients.clients().create(client)) {
            assertEquals(201, created.getStatus());
            id = ofMaster.clients().findByClientId("other-app").getFirst().getId();
        }
        ofClients.clients().get(id).roles().create(roleNamed("helper"));
        RoleRepresentation manage = extensionRoles(ofMaster).get("fuhito-manage").toRepresentation();

        ofClients.clients().get(id).roles().get("helper").addComposites(List.of(manage));

        assertEquals(List.of("fuhito-manage"), compositesOf(ofMaster.clients().get(id).roles(), "helper"));
        // A partial import needs manage-realm.
        var roles = new RolesRepresentation();
        roles.setRealm(List.of(withErase("imported-by-clients-admin")));
        try (Response imported = ofClients.partialImport(partialImportOf("FAIL", roles))) {
            assertEquals(403, imported.getStatus());
        }
    }

    @Test
    void aHolderOfManageRealmMakesARoleOfTheRealmContainARoleOfTheExtensionWithAPartialImport() {
        ofRealm.roles().create(roleNamed("helper"));
        RoleRepresentation erase = extensionRoles(ofMaster).get("fuhito-erase").toRepresentation();
        // The endpoint asks for the permission to manage the client of the contained role too.
        assertThrows(ForbiddenException.class, () -> ofRealm.roles().get("helper").addComposites(List.of(erase)));

        var roles = new RolesRepresentation();
        roles.setRealm(List.of(withErase("imported")));
        try (Response imported = ofRealm.partialImport(partialImportOf("FAIL", roles))) {
            assertEquals(200, imported.getStatus());
        }

        assertEquals(List.of("fuhito-erase"), ofMaster.roles().get("imported").getRoleComposites().stream()
                .map(RoleRepresentation::getName).toList());
    }

    @Test
    void aHolderOfManageRealmPutsANewRoleInPlaceOfARoleOfTheExtensionWithAPartialImport() {
        String reader = realm.createUser("structure-reader");
        ofMaster.users().get(reader).roles().clientLevel(management).add(List.of(
                extensionRoles(ofMaster).get("fuhito-view-structure").toRepresentation()));
        var roles = new RolesRepresentation();
        roles.setClient(Map.of(MANAGEMENT, List.of(withErase("fuhito-view-structure"))));

        try (Response imported = ofRealm.partialImport(partialImportOf("OVERWRITE", roles))) {
            assertEquals(200, imported.getStatus());
        }

        // The new role has what the import gives. No user holds it, and no role contains it.
        assertEquals(List.of("fuhito-erase"), compositesOf(extensionRoles(ofMaster), "fuhito-view-structure"));
        assertEquals(List.of(), extensionRoles(ofMaster).get("fuhito-view-structure").getUserMembers().stream()
                .map(UserRepresentation::getUsername).toList());
        assertEquals(List.of(), compositesOf(extensionRoles(ofMaster), "fuhito-view-people"));
    }

    @Test
    void onlyAHolderOfManageRealmSetsARealmAttribute() {
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        RealmResource ofUsers = PermissionsIT.loginWithRoles(admin, realm.name, MANAGEMENT, "users-admin",
                "manage-users")
                .realm(realm.name);
        RealmResource ofWriter = PermissionsIT.loginWithRoles(admin, realm.name, MANAGEMENT, "writer", "fuhito-manage")
                .realm(realm.name);
        RealmRepresentation settings = ofMaster.toRepresentation();
        Map<String, String> attributes = new HashMap<>(settings.getAttributes());
        attributes.put("fuhito.sources.writer", "hr payroll");
        settings.setAttributes(attributes);

        for (RealmResource caller : List.of(ofClients, ofUsers, ofWriter)) {
            assertThrows(ForbiddenException.class, () -> caller.update(settings));
        }
        ofRealm.update(settings);

        assertEquals("hr payroll", ofMaster.toRepresentation().getAttributes().get("fuhito.sources.writer"));
    }
}
