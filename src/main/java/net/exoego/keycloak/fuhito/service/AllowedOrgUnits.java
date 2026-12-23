package net.exoego.keycloak.fuhito.service;

import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;

/**
 * The org units that a client may read and write.
 *
 * @param client the ID of the client
 * @param setting the name of the setting that names the org units
 * @param everywhere true when the client may write for the whole realm
 * @param orgUnitIds the IDs of the org units that the setting names, none when the client may write for the whole realm
 */
public record AllowedOrgUnits(String client, String setting, boolean everywhere, Set<OrgUnitId> orgUnitIds) {

    /**
     * Makes the error for an org unit outside the range of the client.
     *
     * @param orgUnitId the ID of the org unit, or {@code *} for the whole realm
     * @return the error
     */
    public FuhitoException notAllowed(String orgUnitId) {
        return FuhitoException.forbiddenTarget("org_unit.not_allowed",
                Map.of("orgUnitId", orgUnitId, "client", client, "setting", setting));
    }
}
