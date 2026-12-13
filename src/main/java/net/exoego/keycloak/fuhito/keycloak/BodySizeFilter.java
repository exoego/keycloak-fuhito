package net.exoego.keycloak.fuhito.keycloak;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import net.exoego.keycloak.fuhito.rest.RestoreOnly;
import org.keycloak.services.ErrorResponseException;
import org.keycloak.utils.KeycloakSessionUtil;

/**
 * Refuses a body of more than 10 MiB for every endpoint of the extension but the restore. A large restore needs a
 * higher limit of Keycloak, and that limit holds for every request. It runs after {@link BodyRoleFilter}, so a caller
 * without the role gets 403 for a body of any size.
 */
@Provider
@Priority(Priorities.ENTITY_CODER)
public class BodySizeFilter implements ContainerRequestFilter {

    /** The default limit of Keycloak. */
    static final long MAX = 10L * 1024 * 1024;

    static final String TOO_LARGE = "request.too_large";

    private static final String EXTENSION = "net.exoego.keycloak.fuhito.";

    @Context
    ResourceInfo endpoint;

    /**
     * Creates the filter.
     */
    public BodySizeFilter() {
    }

    @Override
    public void filter(ContainerRequestContext request) {
        if (!endpoint.getResourceClass().getName().startsWith(EXTENSION)
                || !limitsBody(endpoint.getResourceMethod())) {
            return;
        }
        String length = request.getHeaderString(HttpHeaders.CONTENT_LENGTH);
        if (length == null) {
            // A chunked body tells its size only at its end.
            request.setEntityStream(new Limited(request.getEntityStream(), MAX, BodySizeFilter::tooLarge));
        } else if (Long.parseLong(length) > MAX) {
            throw tooLarge();
        }
    }

    static boolean limitsBody(Method method) {
        return BodyRoleFilter.readsBody(method) && !method.isAnnotationPresent(RestoreOnly.class);
    }

    private static ErrorResponseException tooLarge() {
        return new ErrorResponseException(KeycloakRequestContext.errorResponse(Response.Status.REQUEST_ENTITY_TOO_LARGE,
                TOO_LARGE, Map.of("max", Long.toString(MAX)),
                KeycloakRequestContext.localeOf(KeycloakSessionUtil.getKeycloakSession())));
    }

    /**
     * A stream that fails when it has more bytes than a limit.
     */
    static final class Limited extends FilterInputStream {

        private final Supplier<? extends RuntimeException> tooLarge;
        private long left;

        Limited(InputStream body, long max, Supplier<? extends RuntimeException> tooLarge) {
            super(body);
            this.left = max;
            this.tooLarge = tooLarge;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            countBytes(value < 0 ? 0 : 1);
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            int read = super.read(bytes, offset, length);
            countBytes(Math.max(read, 0));
            return read;
        }

        @Override
        public long skip(long bytes) throws IOException {
            long skipped = super.skip(bytes);
            countBytes(skipped);
            return skipped;
        }

        @Override
        public boolean markSupported() {
            return false;
        }

        private void countBytes(long bytes) {
            left -= bytes;
            if (left < 0) {
                throw tooLarge.get();
            }
        }
    }
}
