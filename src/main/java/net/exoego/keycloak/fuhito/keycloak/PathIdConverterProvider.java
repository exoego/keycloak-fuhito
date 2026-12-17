package net.exoego.keycloak.fuhito.keycloak;

import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ParamConverter;
import jakarta.ws.rs.ext.ParamConverterProvider;
import jakarta.ws.rs.ext.Provider;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.AttributeDefinitionId;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.HierarchyId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.ReportingLineId;
import net.exoego.keycloak.fuhito.domain.UnitRoleId;
import org.keycloak.services.ErrorResponseException;
import org.keycloak.utils.KeycloakSessionUtil;

/**
 * Reads an {@link ExtensionId} of the path of a request to the extension. An ID in another form fails with 404 and
 * the error that the endpoint gives when nothing has the ID. JAX-RS would answer 404 with no code and no value, as
 * the type of the ID does not take the text. JAX-RS converts the path after the request filters, so a bad query fails
 * first. An ID of a query is checked by {@link QueryParameterFilter}, so this provider gives it no converter.
 */
@Provider
public class PathIdConverterProvider implements ParamConverterProvider {

    /**
     * A kind of ID in a path.
     *
     * @param notFound the error of a missing resource of the kind
     * @param type makes the ID from its text
     */
    record Kind(String notFound, Function<String, ? extends ExtensionId> type) {
    }

    /** The kinds of ID in a path, by their type. */
    static final Map<Class<?>, Kind> KINDS = Map.ofEntries(
            Map.entry(AssignmentId.class, new Kind("assignment.not_found", AssignmentId::new)),
            Map.entry(AttributeDefinitionId.class, new Kind("attribute.not_found", AttributeDefinitionId::new)),
            Map.entry(ChangeOrderId.class, new Kind("change_order.not_found", ChangeOrderId::new)),
            Map.entry(EmploymentId.class, new Kind("employment.not_found", EmploymentId::new)),
            Map.entry(HierarchyId.class, new Kind("hierarchy.not_found", HierarchyId::new)),
            Map.entry(OrgUnitId.class, new Kind("org_unit.not_found", OrgUnitId::new)),
            Map.entry(PeriodOfServiceId.class, new Kind("period_of_service.not_found", PeriodOfServiceId::new)),
            Map.entry(PersonId.class, new Kind("person.not_found", PersonId::new)),
            Map.entry(QualificationId.class, new Kind("qualification.not_found", QualificationId::new)),
            Map.entry(RefItemId.class, new Kind("ref_item.not_found", RefItemId::new)),
            Map.entry(ReportingLineId.class, new Kind("reporting_line.not_found", ReportingLineId::new)),
            Map.entry(UnitRoleId.class, new Kind("unit_role.not_found", UnitRoleId::new)));

    /**
     * Creates the provider.
     */
    public PathIdConverterProvider() {
    }

    @Override
    public <T> ParamConverter<T> getConverter(Class<T> rawType, Type genericType, Annotation[] annotations) {
        Kind kind = KINDS.get(rawType);
        Optional<String> name = pathParameterOf(annotations);
        if (kind == null || name.isEmpty()) {
            return null;
        }
        return new ParamConverter<>() {
            @Override
            public T fromString(String value) {
                missingResource(kind, name.get(), value).ifPresent(problem -> {
                    throw new ErrorResponseException(KeycloakRequestContext.errorResponse(Response.Status.NOT_FOUND,
                            problem.code(), problem.params(),
                            KeycloakRequestContext.localeOf(KeycloakSessionUtil.getKeycloakSession())));
                });
                return rawType.cast(kind.type().apply(value));
            }

            @Override
            public String toString(T value) {
                return ((ExtensionId) value).value();
            }
        };
    }

    /**
     * Returns the error of an ID of a path that has another form than the extension gives.
     *
     * @param kind the kind of the ID
     * @param name the name of the path parameter
     * @param value the text of the path
     * @return the error, with the text under the name of the parameter, or empty when the text has the form
     */
    static Optional<QueryParameterFilter.Problem> missingResource(Kind kind, String name, String value) {
        if (ExtensionId.hasForm(value)) {
            return Optional.empty();
        }
        return Optional.of(new QueryParameterFilter.Problem(kind.notFound(), Map.of(name, value)));
    }

    private static Optional<String> pathParameterOf(Annotation[] annotations) {
        if (annotations == null) {
            return Optional.empty();
        }
        for (Annotation annotation : annotations) {
            if (annotation instanceof PathParam path) {
                return Optional.of(path.value());
            }
        }
        return Optional.empty();
    }
}
