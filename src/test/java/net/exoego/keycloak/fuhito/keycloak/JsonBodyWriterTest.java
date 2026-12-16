package net.exoego.keycloak.fuhito.keycloak;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.MediaType;
import net.exoego.keycloak.fuhito.rest.OrgUnitsResource;
import org.junit.jupiter.api.Test;
import org.keycloak.services.resources.admin.RealmAdminResource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonBodyWriterTest {

    record Period(String id, LocalDate validFrom, LocalDate validTo) {
    }

    private static JsonBodyWriter writerFor(Class<?> resource) {
        JsonBodyWriter writer = new JsonBodyWriter();
        writer.endpoint = new ResourceInfo() {
            @Override
            public Method getResourceMethod() {
                return null;
            }

            @Override
            public Class<?> getResourceClass() {
                return resource;
            }
        };
        return writer;
    }

    private static boolean writesResponsesOf(Class<?> resource) {
        return writerFor(resource).isWriteable(Period.class, Period.class, new Annotation[0],
                MediaType.APPLICATION_JSON_TYPE);
    }

    @Test
    void writesOnlyTheResponsesOfTheExtension() {
        assertTrue(writesResponsesOf(OrgUnitsResource.class));
        assertFalse(writesResponsesOf(RealmAdminResource.class));
        // No endpoint answers, such as for a path that none has.
        assertFalse(writesResponsesOf(null));
    }

    @Test
    void writesADateAsTheTextThatARequestGives() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream() {
            @Override
            public void close() {
                throw new AssertionError("JAX-RS closes the stream");
            }
        };
        writerFor(OrgUnitsResource.class).writeTo(List.of(new Period("p", LocalDate.of(2026, 12, 16), null)),
                List.class, List.class, new Annotation[0], MediaType.APPLICATION_JSON_TYPE, null, out);

        JsonNode written = new ObjectMapper().readTree(out.toString(StandardCharsets.UTF_8));
        assertEquals(new ObjectMapper().readTree("[{\"id\": \"p\", \"validFrom\": \"2026-12-16\"}]"), written);
    }

    @Test
    void anAdminEventGetsADateAsText() {
        assertEquals("{\"id\":\"p\",\"validFrom\":\"0001-01-01\",\"validTo\":\"9999-12-31\"}",
                JsonBodyWriter.MAPPER.valueToTree(new Period("p", LocalDate.of(1, 1, 1), LocalDate.of(9999, 12, 31)))
                        .toString());
    }
}
