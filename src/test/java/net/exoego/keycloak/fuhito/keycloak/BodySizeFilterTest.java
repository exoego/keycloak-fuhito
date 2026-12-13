package net.exoego.keycloak.fuhito.keycloak;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodySizeFilterTest {

    private static InputStream limitedStream(int size, long max) {
        return new BodySizeFilter.Limited(new ByteArrayInputStream(new byte[size]), max, TooLarge::new);
    }

    @Test
    void aBodyOfTheLimitIsReadToItsEnd() throws Exception {
        assertArrayEquals(new byte[3], limitedStream(3, 3).readAllBytes());
        InputStream single = limitedStream(1, 1);
        assertEquals(0, single.read());
        assertEquals(-1, single.read());
        assertEquals(-1, single.read());
    }

    @Test
    void aBodyPastTheLimitFailsForEachWayToReadIt() throws Exception {
        assertThrows(TooLarge.class, () -> limitedStream(4, 3).readAllBytes());
        assertThrows(TooLarge.class, () -> limitedStream(4, 3).skip(4));
        InputStream single = limitedStream(2, 1);
        assertEquals(0, single.read());
        assertThrows(TooLarge.class, single::read);
    }

    @Test
    void theDocumentGives413ToEachEndpointWithALimit() throws Exception {
        Set<String> documented = new TreeSet<>();
        QueryParameterFilterTest.apiOperations().forEach((name, operation) -> {
            if (operation.get("responses").has("413")) {
                documented.add(name);
            }
        });
        Set<String> limited = new TreeSet<>();
        QueryParameterFilterTest.resourceEndpoints().forEach((name, method) -> {
            if (BodySizeFilter.limitsBody(method)) {
                limited.add(name);
            }
        });

        assertEquals(limited, documented);
        assertTrue(limited.contains("POST /imports"));
        assertFalse(limited.contains("POST /restore"));
    }

    // A reset would count the same bytes twice.
    @Test
    void theStreamHasNoMark() {
        assertFalse(limitedStream(1, 1).markSupported());
    }

    private static final class TooLarge extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
