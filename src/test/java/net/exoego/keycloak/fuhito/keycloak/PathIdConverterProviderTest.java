package net.exoego.keycloak.fuhito.keycloak;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.ext.ParamConverter;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PathIdConverterProviderTest {

    private static final String ID = "9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e";

    static class Endpoints {

        public String readUnit(@PathParam("id") OrgUnitId id, @QueryParam("orgUnitId") OrgUnitId orgUnitId,
                @PathParam("userId") String userId) {
            return id.value() + orgUnitId + userId;
        }
    }

    private static Annotation[] annotationsOf(int index) throws Exception {
        Method read = Endpoints.class.getDeclaredMethod("readUnit", OrgUnitId.class, OrgUnitId.class, String.class);
        return read.getParameterAnnotations()[index];
    }

    @Test
    void anIdInAnotherFormNamesNoResource() {
        PathIdConverterProvider.Kind units = PathIdConverterProvider.KINDS.get(OrgUnitId.class);

        for (String bad : List.of("nope", "count", ID.toUpperCase(Locale.ROOT), "\u0000", "a\u0000b", " ")) {
            assertEquals(Optional.of(new QueryParameterFilter.Problem("org_unit.not_found", Map.of("id", bad))),
                    PathIdConverterProvider.missingResource(units, "id", bad), bad);
        }
        assertEquals(Optional.empty(), PathIdConverterProvider.missingResource(units, "id", ID));
    }

    @Test
    void onlyAnIdOfAPathGetsAConverter() throws Exception {
        PathIdConverterProvider provider = new PathIdConverterProvider();

        ParamConverter<OrgUnitId> path = provider.getConverter(OrgUnitId.class, OrgUnitId.class, annotationsOf(0));
        assertEquals(new OrgUnitId(ID), path.fromString(ID));
        assertEquals(ID, path.toString(new OrgUnitId(ID)));
        // The filter of the query checks an ID of a query, and Keycloak checks the ID of a user.
        assertNull(provider.getConverter(OrgUnitId.class, OrgUnitId.class, annotationsOf(1)));
        assertNull(provider.getConverter(String.class, String.class, annotationsOf(2)));
        assertNull(provider.getConverter(OrgUnitId.class, OrgUnitId.class, null));
    }

    // Every ID in a path has a type of its own, so the provider checks it and knows the error of its kind.
    @Test
    void everyIdInAPathOfTheExtensionHasAKind() {
        Set<Class<?>> kinds = new HashSet<>();
        for (Method method : QueryParameterFilterTest.resourceEndpoints().values()) {
            for (Parameter parameter : method.getParameters()) {
                PathParam name = parameter.getAnnotation(PathParam.class);
                if (name == null || Set.of("userId", "code", "list").contains(name.value())) {
                    continue;
                }
                String where = method.getDeclaringClass().getSimpleName() + "." + method.getName();
                assertTrue(ExtensionId.class.isAssignableFrom(parameter.getType()), where);
                assertTrue(PathIdConverterProvider.KINDS.containsKey(parameter.getType()), where);
                kinds.add(parameter.getType());
            }
        }
        assertEquals(PathIdConverterProvider.KINDS.keySet(), kinds);
    }
}
