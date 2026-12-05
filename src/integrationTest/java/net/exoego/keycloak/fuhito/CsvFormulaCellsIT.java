package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Texts that a spreadsheet would run as a formula, or that the import would take as an order.
 */
class CsvFormulaCellsIT {

    private static final List<String> NAMES = List.of("=1+1", "+cmd", "-A1", "@SUM(A1)", "'quoted", "#CLEAR", "-5");

    @Test
    void anExportMarksSuchACellAndLoadsAgainWithNoChange() throws Exception {
        TestRealm realm = TestRealm.create("csv-formula-cells");
        Api api = realm.api;
        Map<String, String> ids = new LinkedHashMap<>();
        for (String name : NAMES) {
            ids.put(name, create(api, name));
        }

        HttpResponse<String> exported = api.get("/imports/csv/org-units?asOf=2026-05-01");

        assertEquals(200, exported.statusCode(), exported.body());
        for (String cell : List.of(",'=1+1,", ",'+cmd,", ",'-A1,", ",'@SUM(A1),", ",''quoted,", ",'#CLEAR,", ",-5,")) {
            assertTrue(exported.body().contains(cell), cell + " in " + exported.body());
        }
        JsonNode report = load(api, exported.body());
        assertEquals(0, report.get("errors").size(), report.toString());
        JsonNode counts = report.get("counts").get("orgUnits");
        assertEquals(0, counts.get("created").asInt() + counts.get("changed").asInt(), counts.toString());
        for (Map.Entry<String, String> unit : ids.entrySet()) {
            assertEquals(unit.getKey(), nameOf(api, unit.getValue()));
        }
    }

    @Test
    void aFileSetsATextWithTheMarkAndClearsWithNoMark() throws Exception {
        TestRealm realm = TestRealm.create("csv-marked-cells");
        Api api = realm.api;
        String id = create(api, "Ward");
        assertEquals(200, api.putWithVersion("/org-units/" + id, """
                {"primaryLanguage": "ja", "names": {"ja": {"name": "Ward", "shortName": "W"}},
                 "validFrom": "2026-04-01"}""").statusCode());

        JsonNode marked = load(api, "id,name,shortName\r\n" + id + ",'=2+2,'#CLEAR\r\n");

        assertEquals(0, marked.get("errors").size(), marked.toString());
        JsonNode unit = Api.json(api.get("/org-units/" + id + "?asOf=2026-05-01"));
        assertEquals("=2+2", unit.get("name").asText());
        assertEquals("#CLEAR", unit.get("shortName").asText());

        JsonNode cleared = load(api, "id,shortName\r\n" + id + ",#CLEAR\r\n");

        assertEquals(0, cleared.get("errors").size(), cleared.toString());
        assertTrue(Api.json(api.get("/org-units/" + id + "?asOf=2026-05-01")).path("shortName").isMissingNode());
    }

    private static String create(Api api, String name) throws Exception {
        HttpResponse<String> created = api.post("/org-units", new ObjectMapper().writeValueAsString(Map.of(
                "primaryLanguage", "ja", "names", Map.of("ja", Map.of("name", name)), "validFrom", "2026-04-01")));
        assertEquals(201, created.statusCode(), created.body());
        return Api.json(created).get("id").asText();
    }

    private static JsonNode load(Api api, String csv) throws Exception {
        HttpResponse<String> loaded = api.postBytes("/imports/csv/org-units?effectiveDate=2026-05-01",
                "text/csv; charset=UTF-8", csv.getBytes(StandardCharsets.UTF_8));
        assertEquals(200, loaded.statusCode(), loaded.body());
        return Api.json(loaded);
    }

    private static String nameOf(Api api, String id) throws Exception {
        return Api.json(api.get("/org-units/" + id + "?asOf=2026-05-01")).get("name").asText();
    }
}
