package net.exoego.keycloak.fuhito;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;

// A body that is not JSON gets 400 when the server reads it. So 403 for such a body shows that the role was checked
// before the body was read.
class RoleBeforeBodyIT {

    private static final String NOT_JSON = "{";

    @Test
    void aCallerWithoutTheRoleOfAWriteGets403BeforeTheBodyIsRead() throws Exception {
        TestRealm realm = TestRealm.create("role-before-body");
        Keycloak admin = KEYCLOAK.getKeycloakAdminClient();
        Api none = PermissionsIT.administrator(admin, realm.name, "realm-management", "no-role", "view-realm");
        Api structure = PermissionsIT.administrator(admin, realm.name, "realm-management", "structure",
                "fuhito-view-structure");
        Api people = PermissionsIT.administrator(admin, realm.name, "realm-management", "people",
                "fuhito-view-people");
        Api eraser = PermissionsIT.administrator(admin, realm.name, "realm-management", "eraser", "fuhito-erase");
        Api manager = PermissionsIT.administrator(admin, realm.name, "realm-management", "manager",
                "fuhito-manage");
        Api restorer = PermissionsIT.administrator(admin, realm.name, "realm-management", "restorer",
                "fuhito-restore");
        List<String> posts = List.of("/imports", "/restore", "/reorganizations", "/periods-of-service/transfers",
                "/people", "/org-units", "/change-orders", "/staff");
        List<String> puts = List.of("/people/p", "/org-units/u", "/org-units/u/organization", "/change-orders/o");

        // The answer is the one of an endpoint that checks the role itself.
        String forbidden = none.get("/people").body();
        for (Api api : List.of(none, structure, people, eraser)) {
            for (String path : posts) {
                assertEquals(403, api.post(path, NOT_JSON).statusCode(), path);
                assertEquals(forbidden, api.post(path, NOT_JSON).body(), path);
                // Nor does the caller learn which query the endpoint takes.
                assertEquals(403, api.post(path + "?nope=1", NOT_JSON).statusCode(), path);
            }
            for (String path : puts) {
                assertEquals(403, api.put(path, NOT_JSON).statusCode(), path);
            }
        }
        // A restore needs its own role, which the role of a write does not give.
        assertEquals(403, manager.post("/restore", NOT_JSON).statusCode());
        assertEquals(403, manager.post("/restore", "{}").statusCode());
        for (Api api : List.of(manager, restorer)) {
            for (String path : posts) {
                if (api == restorer || !path.equals("/restore")) {
                    assertEquals(400, api.post(path, NOT_JSON).statusCode(), path);
                }
            }
            for (String path : puts) {
                assertEquals(400, api.put(path, NOT_JSON).statusCode(), path);
            }
        }
    }
}
