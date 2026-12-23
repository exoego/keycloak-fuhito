package net.exoego.keycloak.fuhito;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A call of a write operation of the API.
 *
 * @param operation the method and the path as docs/openapi.yaml has them
 * @param path the path of the call
 * @param body the body of the call, or null for none
 */
record WriteCall(String operation, String path, String body) {

    HttpResponse<String> sendAs(Api api) throws Exception {
        if (operation.endsWith("/imports/csv/{list}")) {
            return api.postBytes(path, "text/csv; charset=UTF-8", body.getBytes(StandardCharsets.UTF_8));
        }
        return switch (operation.split(" ", -1)[0]) {
            case "POST" -> api.postWithVersion(path, body);
            case "PUT" -> api.putWithVersion(path, body);
            default -> api.deleteWithVersion(path);
        };
    }

    // Every operation of the API that is not a read.
    static Set<String> writeOperations() throws Exception {
        Pattern pathLine = Pattern.compile("  (/\\S*):");
        Pattern methodLine = Pattern.compile("    (post|put|patch|delete):");
        Set<String> operations = new HashSet<>();
        String path = null;
        for (String line : Files.readAllLines(Path.of("docs/openapi.yaml"))) {
            Matcher ofPath = pathLine.matcher(line);
            Matcher ofMethod = methodLine.matcher(line);
            if (ofPath.matches()) {
                path = ofPath.group(1);
            } else if (ofMethod.matches()) {
                operations.add(ofMethod.group(1).toUpperCase(Locale.ROOT) + " " + path);
            }
        }
        return operations;
    }
}
