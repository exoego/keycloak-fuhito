package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.keycloak.representations.userprofile.config.UPAttribute;
import org.keycloak.representations.userprofile.config.UPAttributePermissions;
import org.keycloak.representations.userprofile.config.UPConfig;

import static net.exoego.keycloak.fuhito.KeycloakEnvironment.KEYCLOAK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * User attributes as an identity provider would set them over SCIM. Here the admin API sets them.
 */
class AttributeSyncIT {

    private Keycloak admin;
    private String realm;
    private Api api;

    private void createRealm(Map<String, String> attributes) {
        admin = KEYCLOAK.getKeycloakAdminClient();
        var representation = new RealmRepresentation();
        realm = "attribute-sync-" + UUID.randomUUID();
        representation.setRealm(realm);
        representation.setEnabled(true);
        representation.setAttributes(attributes);
        TestRealm.withTimeZone(representation);
        TestRealm.createRealm(admin, representation);
        // Without this, the user profile of Keycloak drops attributes that it does not know.
        UPConfig profile = admin.realm(realm).users().userProfile().getConfiguration();
        profile.setUnmanagedAttributePolicy(UPConfig.UnmanagedAttributePolicy.ADMIN_EDIT);
        admin.realm(realm).users().userProfile().update(profile);
        api = new Api(realm, admin.tokenManager().getAccessTokenString());
        TestRealm.legalEntity(api, "法人");
    }

    private String createUser(String username, Map<String, String> attributes) {
        var user = new UserRepresentation();
        user.setUsername(username);
        user.setEnabled(true);
        attributes.forEach(user::singleAttribute);
        try (Response response = admin.realm(realm).users().create(user)) {
            assertEquals(201, response.getStatus());
            return CreatedResponseUtil.getCreatedId(response);
        }
    }

    private void setAttributes(String userId, Map<String, String> attributes) {
        UserRepresentation user = admin.realm(realm).users().get(userId).toRepresentation();
        user.setAttributes(null);
        attributes.forEach(user::singleAttribute);
        admin.realm(realm).users().get(userId).update(user);
    }

    private String createUnit(String name, String code, String parentId) throws Exception {
        String more = (code == null ? "" : ", \"code\": \"" + code + "\"")
                + (parentId == null ? "" : ", \"parentId\": \"" + parentId + "\"");
        HttpResponse<String> response = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"" + name + "\"}}" + more + ", \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, response.statusCode(), response.body());
        return Api.jsonBody(response).get("id").asText();
    }

    private JsonNode runSync(String query) throws Exception {
        HttpResponse<String> response = api.postJson("/attribute-sync/run" + query, "");
        assertEquals(200, response.statusCode(), response.body());
        if (!query.contains("dryRun=true")) {
            assertEquals("DONE", Api.jsonBody(api.sendGet("/attribute-sync/last-run")).get("state").asText());
        }
        return Api.jsonBody(response);
    }

    private JsonNode assignmentsOf(String userId) throws Exception {
        return Api.jsonBody(api.sendGet("/users/" + userId + "/assignments"));
    }

    @Test
    void buildsAssignmentsFromUserAttributesAndFollowsChanges() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true"));
        String hospital = createUnit("X病院", null, null);
        String medicine = createUnit("内科", "naika", hospital);
        String surgery = createUnit("外科", null, hospital);
        assertEquals(201, api.postJson("/ref-items", "{\"kind\": \"JOB_TITLE\", \"code\": \"director\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"部長\"}}}").statusCode());
        String boss = createUser("boss", Map.of("department", "naika", "title", "部長", "employeeNumber", "E-001"));
        String chief = createUser("chief", Map.of("department", "外科"));
        String alice = createUser("alice", Map.of("department", "内科", "manager", boss, "employeeNumber", "E-002"));
        createUser("no-department", Map.of("title", "部長"));
        String lost = createUser("lost", Map.of("department", "存在しない部署"));

        JsonNode dryRun = runSync("?dryRun=true");
        assertTrue(dryRun.get("dryRun").asBoolean());
        assertEquals(3, dryRun.get("assignmentsAdded").asInt());
        assertEquals(0, assignmentsOf(alice).size());
        // A dry run wrote nothing, so it is not the last run.
        assertEquals(404, api.sendGet("/attribute-sync/last-run").statusCode());

        JsonNode first = runSync("");

        assertEquals(4, first.get("users").asInt());
        assertEquals(3, first.get("periodsOfServiceStarted").asInt());
        assertEquals(3, first.get("assignmentsAdded").asInt());
        assertEquals(1, first.get("reportingLinesChanged").asInt());
        assertEquals(1, first.get("unmatched").size());
        JsonNode unmatched = first.get("unmatched").get(0);
        assertEquals(lost, unmatched.get("userId").asText());
        assertEquals("department", unmatched.get("field").asText());
        assertEquals("存在しない部署", unmatched.get("value").asText());
        assertEquals("unknown", unmatched.get("reason").asText());

        JsonNode ofBoss = assignmentsOf(boss).get(0);
        assertEquals(medicine, ofBoss.get("orgUnitId").asText());
        assertEquals("director", ofBoss.get("jobTitle").asText());
        assertEquals("E-001", ofBoss.get("staffNumber").asText());
        assertTrue(ofBoss.get("primary").asBoolean());
        // The sync uses the date of the server. The container runs in UTC, whatever the zone of this test is.
        assertEquals(LocalDate.now(ZoneOffset.UTC).toString(), ofBoss.get("validFrom").asText());
        assertEquals(medicine, assignmentsOf(alice).get(0).get("orgUnitId").asText());
        JsonNode managers = Api.jsonBody(api.sendGet("/users/" + alice + "/managers"));
        assertEquals(List.of(boss), managers.findValuesAsText("userId"));
        assertFalse(managers.get(0).get("derived").asBoolean());
        assertEquals(0, assignmentsOf(lost).size());

        // The writes are in the change log, like any other write.
        String aliceAssignment = assignmentsOf(alice).get(0).get("assignmentId").asText();
        assertEquals(List.of("CREATE"), Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_ASSIGNMENT&resourceId=" + aliceAssignment)).findValuesAsText("operation"));
        JsonNode lineEntries = Api.jsonBody(api.sendGet("/change-log?resourceType=FUHITO_REPORTING_LINE"));
        assertEquals(List.of("CREATE"), lineEntries.findValuesAsText("operation"));
        assertEquals(boss,
                Api.jsonBody(api.sendGet("/reporting-lines/" + lineEntries.get(0).get("resourceId").asText()))
                .get("managerUserId").asText());

        JsonNode again = runSync("");
        for (String count : List.of("periodsOfServiceStarted", "assignmentsAdded", "assignmentsMoved",
                "assignmentsChanged", "assignmentsEnded", "reportingLinesChanged")) {
            assertEquals(0, again.get(count).asInt(), count);
        }

        // A new title changes the assignment of the boss. The sync names no version, and counts it up.
        String bossAssignment = "/assignments/" + assignmentsOf(boss).get(0).get("assignmentId").asText();
        long before = Api.jsonBody(api.sendGet(bossAssignment)).get("version").asLong();
        assertEquals(201, api.postJson("/ref-items", "{\"kind\": \"JOB_TITLE\", \"code\": \"head\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"院長\"}}}").statusCode());
        setAttributes(boss, Map.of("department", "naika", "title", "院長", "employeeNumber", "E-001"));
        assertEquals(1, runSync("").get("assignmentsChanged").asInt());
        assertEquals(before + 1, Api.jsonBody(api.sendGet(bossAssignment)).get("version").asLong());

        // The identity provider moves alice to surgery under the chief, and takes the department from the boss.
        setAttributes(alice, Map.of("department", "外科", "manager", chief));
        setAttributes(boss, Map.of("title", "部長"));

        JsonNode second = runSync("");

        assertEquals(1, second.get("assignmentsMoved").asInt());
        assertEquals(1, second.get("assignmentsEnded").asInt());
        assertEquals(1, second.get("reportingLinesChanged").asInt());
        assertEquals(surgery, assignmentsOf(alice).get(0).get("orgUnitId").asText());
        assertEquals(1, assignmentsOf(alice).size());
        assertEquals(List.of(chief),
                Api.jsonBody(api.sendGet("/users/" + alice + "/managers")).findValuesAsText("userId"));
        assertEquals(0, assignmentsOf(boss).size());
    }

    private JsonNode historyOf(String userId) throws Exception {
        return Api.jsonBody(api.sendGet("/users/" + userId + "/history"));
    }

    @Test
    void aUserWhoLeftGetsANewPeriodOfServiceWhenTheyComeBack() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true"));
        createUnit("内科", "naika", null);
        String alice = createUser("alice", Map.of("department", "naika"));
        String bob = createUser("bob", Map.of("department", "naika"));
        // Alice left in 2025. Her period of service has the ID that the sync gave its periods of service before.
        HttpResponse<String> earlier = api.postJson("/periods-of-service",
                "{\"userId\": \"" + alice + "\", \"validFrom\": "
                + "\"2020-04-01\", \"validTo\": \"2025-04-01\", \"source\": \"scim\", \"externalId\": \"" + alice + "\"}");
        assertEquals(201, earlier.statusCode(), earlier.body());
        String today = LocalDate.now(ZoneOffset.UTC).toString();

        assertEquals(2, runSync("").get("periodsOfServiceStarted").asInt());

        JsonNode ofAlice = historyOf(alice).get("periodsOfService");
        assertEquals(2, ofAlice.size());
        assertEquals("2025-04-01", ofAlice.get(0).get("validTo").asText());
        assertEquals(List.of("scim=" + alice), Api.externalIds(ofAlice.get(0)));
        assertEquals(today, ofAlice.get(1).get("validFrom").asText());
        assertEquals("scim", ofAlice.get(1).get("source").asText());
        assertEquals(List.of(), Api.externalIds(ofAlice.get(1)));
        assertEquals(1, assignmentsOf(alice).size());

        // The person of bob loses the link to the user. The user then has no person and no period of service.
        String oldPerson = historyOf(bob).get("personId").asText();
        HttpResponse<String> unlinked = api.putWithVersion("/people/" + oldPerson, "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"Bob\"}}}");
        assertEquals(200, unlinked.statusCode(), unlinked.body());

        JsonNode back = runSync("");

        assertEquals(1, back.get("periodsOfServiceStarted").asInt());
        assertEquals(1, back.get("assignmentsAdded").asInt());
        JsonNode ofBob = historyOf(bob);
        assertNotEquals(oldPerson, ofBob.get("personId").asText());
        assertEquals(1, ofBob.get("periodsOfService").size());
        assertEquals(1, assignmentsOf(bob).size());
        // The old person keeps the period of service and the assignment, and the sync leaves them alone.
        JsonNode ofOldPerson = Api.jsonBody(api.sendGet("/people/" + oldPerson + "/history"));
        assertEquals(1, ofOldPerson.get("periodsOfService").size());
        assertFalse(ofOldPerson.get("assignments").get(0).has("validTo"), ofOldPerson.toString());
    }

    @Test
    void readsTheAttributeNamesThatTheRealmSets() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true", "fuhito.sync.attribute.department", "busho",
                "fuhito.sync.attribute.title", "yakushoku"));
        String section = createUnit("総務課", null, null);
        assertEquals(201, api.postJson("/ref-items", "{\"kind\": \"JOB_TITLE\", \"code\": \"kacho\", \"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"課長\"}}}").statusCode());
        String user = createUser("kacho", Map.of("busho", "総務課", "yakushoku", "kacho", "department", "ignored"));

        JsonNode report = runSync("");

        assertEquals(1, report.get("assignmentsAdded").asInt());
        assertEquals(0, report.get("unmatched").size());
        assertEquals(section, assignmentsOf(user).get(0).get("orgUnitId").asText());
        assertEquals("kacho", assignmentsOf(user).get(0).get("jobTitle").asText());
    }

    private void changeProfile(java.util.function.Consumer<UPConfig> change) {
        UPConfig profile = admin.realm(realm).users().userProfile().getConfiguration();
        change.accept(profile);
        admin.realm(realm).users().userProfile().update(profile);
    }

    private static UPAttribute profileAttribute(String name, String... editors) {
        return new UPAttribute(name, new UPAttributePermissions(Set.of("admin"), Set.of(editors)));
    }

    @Test
    void aRealmWhoseUsersCanWriteAnyAttributeGetsNothing() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true", "fuhito.sync.attribute.title", "department"));
        createUnit("内科", null, null);
        String user = createUser("alice", Map.of("department", "内科"));
        changeProfile(profile -> profile.setUnmanagedAttributePolicy(UPConfig.UnmanagedAttributePolicy.ENABLED));

        HttpResponse<String> response = api.postJson("/attribute-sync/run", "");

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("sync.attribute_editable_by_user", Api.jsonBody(response).get("error").asText());
        assertEquals("department, employeeNumber, manager",
                Api.jsonBody(response).path("params").path("attributes").asText());
        assertEquals(409, api.postJson("/attribute-sync/run?dryRun=true", "").statusCode());
        assertEquals(0, assignmentsOf(user).size());
    }

    @Test
    void anAttributeOfTheProfileFollowsItsOwnPermissions() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true"));
        createUnit("内科", null, null);
        changeProfile(profile -> {
            profile.setUnmanagedAttributePolicy(UPConfig.UnmanagedAttributePolicy.ENABLED);
            profile.addOrReplaceAttribute(profileAttribute("department", "admin"));
            profile.addOrReplaceAttribute(profileAttribute("title", "admin"));
            profile.addOrReplaceAttribute(profileAttribute("employeeNumber", "admin"));
            // No one edits it, as with no permissions at all.
            profile.addOrReplaceAttribute(new UPAttribute("manager"));
        });
        String user = createUser("alice", Map.of("department", "内科"));

        assertEquals(1, runSync("").get("assignmentsAdded").asInt());
        assertEquals(1, assignmentsOf(user).size());

        changeProfile(profile -> profile.addOrReplaceAttribute(profileAttribute("title", "admin", "user")));
        HttpResponse<String> response = api.postJson("/attribute-sync/run", "");

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("title", Api.jsonBody(response).path("params").path("attributes").asText());
    }

    @Test
    void aRealmThatDidNotTurnItOnGetsNothing() throws Exception {
        createRealm(Map.of());
        createUnit("内科", null, null);
        String user = createUser("alice", Map.of("department", "内科"));

        HttpResponse<String> response = api.postJson("/attribute-sync/run", "");

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("sync.disabled", Api.jsonBody(response).get("error").asText());
        assertEquals(0, assignmentsOf(user).size());
        JsonNode run = Api.jsonBody(api.sendGet("/attribute-sync/last-run"));
        assertEquals("FAILED", run.get("state").asText());
        assertEquals("sync.disabled", run.get("error").asText());
        assertEquals(401, new Api(realm, null).postJson("/attribute-sync/run", "").statusCode());
    }

    @Test
    void anAttributeWithOnlySpacesCountsAsMissing() throws Exception {
        // A name of only spaces for an attribute means the default name.
        createRealm(Map.of("fuhito.sync.enabled", "true", "fuhito.sync.attribute.department", " "));
        createUnit("内科", "naika", null);
        String blank = createUser("blank", Map.of("department", " "));
        String padded = createUser("padded", Map.of("department", " naika ", "title", "  "));
        // Keycloak itself stores no value of only spaces. Another user store can hand one over.
        String spaces = createUser("spaces", Map.of("department", "naika"));
        KeycloakEnvironment.runSql("update user_attribute set value = '   ' where user_id = '" + spaces
                + "' and name = 'department'");
        admin.realm(realm).clearUserCache();

        JsonNode report = runSync("");

        assertEquals(1, report.get("assignmentsAdded").asInt());
        assertEquals(0, assignmentsOf(blank).size());
        assertEquals(0, assignmentsOf(spaces).size());
        assertEquals(1, assignmentsOf(padded).size());
        assertEquals(0, report.get("unmatched").size());
    }

    @Test
    void theSyncNamesItsEmployerInARealmWithSeveralLegalEntities() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true", "fuhito.sync.employer", "y-service"));
        createUnit("内科", "naika", null);
        String alice = createUser("alice", Map.of("department", "naika"));

        // The code names no org unit yet.
        HttpResponse<String> unknown = api.postJson("/attribute-sync/run", "");
        assertEquals(409, unknown.statusCode(), unknown.body());
        assertEquals("sync.employer_unknown", Api.jsonBody(unknown).get("error").asText());

        HttpResponse<String> second = api.postJson("/org-units", "{\"primaryLanguage\": \"ja\", \"names\": {\"ja\": {\"name\": \"株式会社Yサービス\"}}, \"code\": \"y-service\", "
                + "\"unitType\": \"legal-entity\", \"validFrom\": \"2020-04-01\"}");
        assertEquals(201, second.statusCode(), second.body());
        String employer = Api.jsonBody(second).get("id").asText();

        assertEquals(1, runSync("").get("periodsOfServiceStarted").asInt());
        assertEquals(employer, Api.jsonBody(api.sendGet("/users/" + alice + "/history")).get("periodsOfService")
                .get(0).get("employerId").asText());
    }

    @Test
    void placesAUserInAnOrgUnitThatClosesLater() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true"));
        String clinic = createUnit("診療所", "clinic", null);
        String end = LocalDate.now(ZoneOffset.UTC).plusMonths(3).toString();
        HttpResponse<String> ended = api.putWithVersion("/org-units/" + clinic + "/end", "{\"validTo\": \"" + end + "\"}");
        assertEquals(200, ended.statusCode(), ended.body());
        String alice = createUser("alice", Map.of("department", "clinic"));

        JsonNode report = runSync("");

        assertEquals(0, report.get("failed").size(), report.toString());
        assertEquals(1, report.get("assignmentsAdded").asInt());
        JsonNode assignment = assignmentsOf(alice).get(0);
        assertEquals(clinic, assignment.get("orgUnitId").asText());
        assertEquals(end, assignment.get("validTo").asText());
    }

    private List<String> changeLog(String resourceType) throws Exception {
        return Api.jsonBody(api.sendGet("/change-log?resourceType=" + resourceType)).findValuesAsText("resourceId");
    }

    @Test
    void theSyncRemovesAnAssignmentOfTodayAlsoWhenAnotherStartsOnItsEnd() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true"));
        createUnit("内科", "naika", null);
        String surgery = createUnit("外科", null, null);
        String alice = createUser("alice", Map.of("department", "naika"));
        assertEquals(1, runSync("").get("assignmentsAdded").asInt());
        String synced = assignmentsOf(alice).get(0).get("assignmentId").asText();
        // An administrator moves alice from tomorrow.
        String tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1).toString();
        HttpResponse<String> move = api.postWithVersion("/assignments/" + synced + "/move", "{\"orgUnitId\": \""
                + surgery + "\", \"validFrom\": \"" + tomorrow + "\"}");
        assertEquals(201, move.statusCode(), move.body());
        String next = Api.jsonBody(move).get("started").get("id").asText();
        assertEquals(List.of(synced), Api.jsonBody(api.sendGet("/assignments/" + next)).get("endedOnStart")
                .findValuesAsText("assignmentId"));

        // The department goes. The sync removes its assignment, which started today and never held.
        setAttributes(alice, Map.of("title", "部長"));
        long version = api.readVersion("/assignments/" + next);
        DerivedReads reads = DerivedReads.beforeWrite(api);
        JsonNode report = runSync("");

        assertEquals(0, report.path("failed").size(), report.toString());
        assertEquals(404, api.sendGet("/assignments/" + synced).statusCode());
        assertFalse(Api.jsonBody(api.sendGet("/assignments/" + next)).has("endedOnStart"));
        // Nobody wrote the next assignment, so it gets a new version and a propagated change of the removal.
        reads.assertEveryChangeIsLogged();
        assertEquals(version + 1, api.readVersion("/assignments/" + next));
        JsonNode propagated = Api.jsonBody(api.sendGet("/change-log?kind=PROPAGATED&resourceId=" + next));
        assertEquals(1, propagated.size(), propagated.toString());
        long cause = propagated.get(0).get("causeSequence").asLong();
        JsonNode write = Api.jsonBody(api.sendGet("/change-log?max=1&after=" + (cause - 1))).get(0);
        assertEquals(List.of("DELETE", "fuhito/assignments/" + synced),
                List.of(write.get("operation").asText(), write.get("resourcePath").asText()));
    }

    @Test
    void aUserThatTheSyncCannotHandleStopsNoOtherUser() throws Exception {
        createRealm(Map.of("fuhito.sync.enabled", "true"));
        String employer = TestRealm.legalEntity(api, "株式会社Yサービス");
        createUnit("内科", "naika", null);
        String alice = createUser("alice", Map.of("department", "naika"));
        String bob = createUser("bob", Map.of("department", "naika"));
        String carol = createUser("carol", Map.of("department", "naika"));
        // Bob has no period of service, and the realm has two legal entities. So the sync cannot tell his employer.
        for (String userId : List.of(alice, carol)) {
            HttpResponse<String> periodOfService = api.postJson("/periods-of-service", "{\"userId\": \"" + userId
                    + "\", \"validFrom\": \"2020-04-01\", \"employerId\": \"" + employer + "\"}");
            assertEquals(201, periodOfService.statusCode(), periodOfService.body());
        }
        List<String> people = changeLog("FUHITO_PERSON");

        JsonNode report = runSync("");

        JsonNode failed = report.get("failed");
        assertEquals(1, failed.size(), report.toString());
        assertEquals(bob, failed.get(0).get("userId").asText());
        assertEquals("period_of_service.employer_required", failed.get(0).get("error").asText());
        assertEquals(0, report.get("periodsOfServiceStarted").asInt());
        assertEquals(2, report.get("assignmentsAdded").asInt());
        assertEquals(1, assignmentsOf(alice).size());
        assertEquals(1, assignmentsOf(carol).size());
        assertEquals(0, assignmentsOf(bob).size());
        // The person that the sync made for bob went away with his transaction.
        assertEquals(people, changeLog("FUHITO_PERSON"));
        assertEquals(2, changeLog("FUHITO_ASSIGNMENT").size());
        assertEquals(1, Api.jsonBody(api.sendGet("/attribute-sync/last-run")).get("report").get("failed").asInt());
    }
}
