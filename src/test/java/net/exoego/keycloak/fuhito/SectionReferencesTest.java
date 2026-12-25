package net.exoego.keycloak.fuhito;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks each place of the documents that names a section by its title with "above" or "below", such as
 * {@code See "Roles" below}. The same document must have a section with that title on that side.
 */
class SectionReferencesTest {

    private static final Pattern REFERENCE = Pattern.compile("\"([^\"]+)\" (above|below)\\b");
    private static final Pattern HEADING = Pattern.compile("#{1,6} (.+)");

    @Test
    void eachSectionThatADocumentNamesAboveOrBelowIsOnThatSide() throws IOException {
        List<String> problems = new ArrayList<>();
        int references = 0;
        for (Path document : markdownFiles()) {
            List<String> lines = Files.readAllLines(document, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                Matcher reference = REFERENCE.matcher(lines.get(i));
                while (reference.find()) {
                    references++;
                    String title = reference.group(1);
                    List<String> side = reference.group(2).equals("above") ? lines.subList(0, i)
                            : lines.subList(i + 1, lines.size());
                    if (side.stream().noneMatch(line -> isHeading(line, title))) {
                        problems.add(document + ":" + (i + 1) + " has no section \"" + title + "\" "
                                + reference.group(2));
                    }
                }
            }
        }

        assertEquals(List.of(), problems);
        assertTrue(references > 0);
    }

    private static List<Path> markdownFiles() throws IOException {
        try (Stream<Path> root = Files.list(Path.of("")); Stream<Path> docs = Files.list(Path.of("docs"))) {
            return Stream.concat(root, docs)
                    .filter(file -> file.getFileName().toString().endsWith(".md"))
                    .sorted()
                    .toList();
        }
    }

    private static boolean isHeading(String line, String title) {
        Matcher heading = HEADING.matcher(line);
        return heading.matches() && heading.group(1).equals(title);
    }
}
