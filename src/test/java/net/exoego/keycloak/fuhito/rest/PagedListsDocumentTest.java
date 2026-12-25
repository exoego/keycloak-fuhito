package net.exoego.keycloak.fuhito.rest;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compares the reads that docs/keycloak-integration.md names as read in pages, as read with a cursor, and as read in
 * pages with no count, with the operations of the OpenAPI document.
 */
class PagedListsDocumentTest {

    private static final Pattern READ = Pattern.compile("`GET (/[^`?]*)`");
    private static final String PAGED = "A list that grows with the realm is read in pages.";
    private static final String CURSOR = "A list that has a cursor is better read with it.";
    private static final String NO_COUNT = "It has no count";

    @Test
    void theDocumentNamesTheReadsThatTheOperationsPage() throws IOException {
        JsonNode document = new ObjectMapper(new YAMLFactory())
                .readTree(new File(System.getProperty("openapi.document")));
        Set<String> paged = new TreeSet<>();
        Set<String> withCursor = new TreeSet<>();
        Set<String> uncounted = new TreeSet<>();
        for (Map.Entry<String, JsonNode> path : document.get("paths").properties()) {
            JsonNode read = path.getValue().path("get");
            Set<String> parameters = queryParametersOf(document, read);
            if (!parameters.contains("max")) {
                continue;
            }
            if (parameters.contains("first")) {
                paged.add(path.getKey());
                if (read.path("responses").path("200").path("headers").has("Link")) {
                    withCursor.add(path.getKey());
                }
            }
            if (!document.get("paths").path(path.getKey() + "/count").has("get")) {
                uncounted.add(path.getKey());
            }
        }
        List<String> lines = Files.readAllLines(Path.of("docs/keycloak-integration.md"), StandardCharsets.UTF_8);

        assertEquals(paged, readsIn(bulletsAfter(lines, PAGED)));
        assertEquals(withCursor, readsIn(List.of(lineWith(lines, CURSOR))));
        assertEquals(uncounted, readsIn(List.of(lineWith(lines, NO_COUNT))));
    }

    private static Set<String> queryParametersOf(JsonNode document, JsonNode operation) {
        Set<String> names = new HashSet<>();
        for (JsonNode parameter : operation.path("parameters")) {
            JsonNode resolved = parameter;
            if (parameter.has("$ref")) {
                String ref = parameter.get("$ref").asText();
                resolved = document.get("components").get("parameters").get(ref.substring(ref.lastIndexOf('/') + 1));
            }
            if (resolved.path("in").asText().equals("query")) {
                names.add(resolved.get("name").asText());
            }
        }
        return names;
    }

    private static String lineWith(List<String> lines, String text) {
        List<String> found = lines.stream().filter(line -> line.contains(text)).toList();
        assertEquals(1, found.size(), text);
        return found.getFirst();
    }

    // The list of bullets that follows the line, after one empty line.
    private static List<String> bulletsAfter(List<String> lines, String text) {
        int first = lines.indexOf(lineWith(lines, text)) + 2;
        int end = first;
        while (lines.get(end).startsWith("- ")) {
            end++;
        }
        return lines.subList(first, end);
    }

    private static Set<String> readsIn(List<String> lines) {
        Set<String> reads = new TreeSet<>();
        lines.forEach(line -> READ.matcher(line).results().forEach(read -> reads.add(read.group(1))));
        return reads;
    }
}
