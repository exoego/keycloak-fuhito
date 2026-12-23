package net.exoego.keycloak.fuhito.keycloak;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.keycloak.models.ClientModel;
import org.keycloak.models.RealmModel;
import org.keycloak.services.resources.admin.fgap.AdminPermissionEvaluator;

import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.service.AllowedOrgUnits;

/**
 * Reads the org units that the client of the caller may write for. A realm attribute names them for each client, with
 * white space between the IDs. A client with no such attribute writes nowhere.
 */
final class ClientOrgUnits implements Supplier<AllowedOrgUnits> {

    /**
     * The start of the name of the realm attribute for a client of the realm. The client ID follows it.
     */
    static final String ATTRIBUTE = "fuhito.allowedOrgUnits.";

    /**
     * The same for a client of another realm, which is the master realm.
     */
    static final String MASTER_ATTRIBUTE = "fuhito.masterAllowedOrgUnits.";

    private static final String EVERYWHERE = "*";
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private final RealmModel realm;
    private final AdminPermissionEvaluator auth;

    ClientOrgUnits(RealmModel realm, AdminPermissionEvaluator auth) {
        this.realm = realm;
        this.auth = auth;
    }

    @Override
    public AllowedOrgUnits get() {
        ClientModel client = auth.adminAuth().getClient();
        String setting = (client.getRealm().getId().equals(realm.getId()) ? ATTRIBUTE : MASTER_ATTRIBUTE)
                + client.getClientId();
        String value = realm.getAttribute(setting);
        boolean everywhere = value != null && value.strip().equals(EVERYWHERE);
        Set<OrgUnitId> orgUnitIds = everywhere ? Set.of() : parseIds(value).orElseThrow(() ->
                FuhitoException.dataConflict("org_unit.setting_invalid", Map.of("setting", setting, "value", value)));
        return new AllowedOrgUnits(client.getClientId(), setting, everywhere, orgUnitIds);
    }

    /**
     * Reads the IDs of the org units.
     *
     * @param value the value of the attribute, or null when the realm has none for the client
     * @return the IDs, none for a missing or empty value, or empty when a part of the value is no ID
     */
    static Optional<Set<OrgUnitId>> parseIds(String value) {
        Set<OrgUnitId> ids = new HashSet<>();
        if (value == null || value.isBlank()) {
            return Optional.of(ids);
        }
        for (String id : SPACES.split(value.strip(), -1)) {
            if (!ExtensionId.hasForm(id)) {
                return Optional.empty();
            }
            ids.add(new OrgUnitId(id));
        }
        return Optional.of(ids);
    }
}
