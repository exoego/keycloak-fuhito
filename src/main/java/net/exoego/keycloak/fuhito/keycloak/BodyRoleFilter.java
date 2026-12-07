package net.exoego.keycloak.fuhito.keycloak;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;

import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.ext.Provider;
import net.exoego.keycloak.fuhito.rest.RestoreOnly;
import org.keycloak.utils.KeycloakSessionUtil;

/**
 * Checks the role of a request to the extension that has a body, before the body is read. JAX-RS reads the body
 * before it calls the endpoint, and the endpoint checks the role. So without this filter, a caller with no role could
 * make the server read a body of any size that Keycloak takes. It runs before {@link QueryParameterFilter}, so such a
 * caller learns nothing of the query that an endpoint takes either.
 */
@Provider
@Priority(Priorities.AUTHORIZATION)
public class BodyRoleFilter implements ContainerRequestFilter {

    // The name of the session attribute that has the context of the request.
    static final String CONTEXT = KeycloakRequestContext.class.getName();

    private static final String EXTENSION = "net.exoego.keycloak.fuhito.";

    // Quarkus REST runs a request filter only for the method that answers, after the resource locators of Keycloak.
    // So the request has its context by now.
    @Context
    ResourceInfo endpoint;

    /**
     * Creates the filter.
     */
    public BodyRoleFilter() {
    }

    @Override
    public void filter(ContainerRequestContext request) {
        if (!endpoint.getResourceClass().getName().startsWith(EXTENSION)) {
            return;
        }
        Method method = endpoint.getResourceMethod();
        if (!readsBody(method)) {
            return;
        }
        KeycloakRequestContext context = KeycloakSessionUtil.getKeycloakSession()
                .getAttribute(CONTEXT, KeycloakRequestContext.class);
        if (method.isAnnotationPresent(RestoreOnly.class)) {
            context.requireRole(FuhitoRoles.RESTORE);
        } else {
            context.requireRole(KeycloakRequestContext.WRITE);
        }
    }

    /**
     * Tells whether JAX-RS reads the body of a request for a resource method. It does so for a parameter that no
     * annotation of JAX-RS binds to another part of the request, such as the path or the query.
     *
     * @param method the resource method
     * @return true when the method takes the body
     */
    static boolean readsBody(Method method) {
        return Arrays.stream(method.getParameters()).anyMatch(BodyRoleFilter::isBody);
    }

    private static boolean isBody(Parameter parameter) {
        for (Annotation annotation : parameter.getAnnotations()) {
            if (annotation.annotationType().getPackageName().startsWith("jakarta.ws.rs")) {
                return false;
            }
        }
        return true;
    }
}
