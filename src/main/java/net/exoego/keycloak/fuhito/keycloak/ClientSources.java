package net.exoego.keycloak.fuhito.keycloak;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.ws.rs.core.Response;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.rest.RequestContext;
import net.exoego.keycloak.fuhito.service.SourceAccess;
import org.keycloak.models.ClientModel;
import org.keycloak.models.RealmModel;
import org.keycloak.services.resources.admin.fgap.AdminPermissionEvaluator;

/**
 * The systems that the client of the caller may write for. A realm attribute lists them for each client, with white
 * space between the names. A client with no such attribute writes for no system.
 */
final class ClientSources implements SourceAccess {

    /**
     * The start of the name of the realm attribute for a client of the realm. The client ID follows it.
     */
    static final String ATTRIBUTE = "fuhito.sources.";

    /**
     * The same for a client of another realm, which is the master realm.
     */
    static final String MASTER_ATTRIBUTE = "fuhito.masterSources.";

    private static final Pattern SPACES = Pattern.compile("\\s+");

    private final RealmModel realm;
    private final AdminPermissionEvaluator auth;
    private final RequestContext context;
    private String setting;
    private Set<String> sources;

    ClientSources(RealmModel realm, AdminPermissionEvaluator auth, RequestContext context) {
        this.realm = realm;
        this.auth = auth;
        this.context = context;
    }

    // An import asks for each row, so the attribute is read once.
    @Override
    public void requireAllowed(SourceSystem source) {
        ClientModel client = auth.adminAuth().getClient();
        if (sources == null) {
            String name = (client.getRealm().getId().equals(realm.getId()) ? ATTRIBUTE : MASTER_ATTRIBUTE)
                    + client.getClientId();
            String value = realm.getAttribute(name);
            sources = parseNames(value).orElseThrow(() -> requestFailure(Response.Status.CONFLICT,
                    "source.setting_invalid", Map.of("setting", name, "value", value)));
            setting = name;
        }
        if (!sources.contains(source.value())) {
            throw requestFailure(Response.Status.FORBIDDEN, "source.not_allowed",
                    Map.of("source", source.value(), "client", client.getClientId(), "setting", setting));
        }
    }

    private RuntimeException requestFailure(Response.Status status, String code, Map<String, String> params) {
        return context.failureWith(KeycloakRequestContext.errorResponse(status, code, params, context.messageLocale()));
    }

    /**
     * Reads the names of the systems.
     *
     * @param value the value of the attribute, or null when the realm has none for the client
     * @return the names, none for a missing or empty value, or empty when a part of the value is no name of a system
     */
    static Optional<Set<String>> parseNames(String value) {
        Set<String> names = new LinkedHashSet<>();
        if (value == null || value.isBlank()) {
            return Optional.of(names);
        }
        for (String name : SPACES.split(value.strip(), -1)) {
            try {
                names.add(Checks.requiredCode("source", name));
            } catch (FuhitoException e) {
                return Optional.empty();
            }
        }
        return Optional.of(names);
    }
}
