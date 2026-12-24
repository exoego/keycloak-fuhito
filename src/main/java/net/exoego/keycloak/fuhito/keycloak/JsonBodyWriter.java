package net.exoego.keycloak.fuhito.keycloak;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyWriter;
import jakarta.ws.rs.ext.Provider;
import org.keycloak.services.util.ObjectMapperResolver;

/**
 * Writes the JSON body of a response of the extension as Keycloak writes a body, but a date as a text in the form
 * {@code YYYY-MM-DD}, as a request gives it. Keycloak would write an array of numbers, such as {@code [2026,12,16]}.
 * Only a response of an endpoint of the extension is written here, so the endpoints of Keycloak write their bodies
 * as before.
 */
@Provider
@Produces(MediaType.APPLICATION_JSON)
public class JsonBodyWriter implements MessageBodyWriter<Object> {

    private static final String EXTENSION = "net.exoego.keycloak.fuhito.";

    // A copy, so that the mapper of Keycloak keeps its settings. JAX-RS closes the stream of the body.
    static final ObjectMapper MAPPER = new ObjectMapperResolver().getContext(Object.class).copy()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(JsonGenerator.Feature.AUTO_CLOSE_TARGET);

    @Context
    ResourceInfo endpoint;

    /**
     * Creates the writer.
     */
    public JsonBodyWriter() {
    }

    @Override
    public boolean isWriteable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
        Class<?> resource = endpoint.getResourceClass();
        return resource != null && resource.getName().startsWith(EXTENSION);
    }

    // sloplint-allow(custom/too-many-params): MessageBodyWriter of JAX-RS fixes the signature
    @Override
    public void writeTo(Object value, Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType,
            MultivaluedMap<String, Object> httpHeaders, OutputStream entityStream) throws IOException {
        MAPPER.writeValue(entityStream, value);
    }
}
