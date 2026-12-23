package net.exoego.keycloak.fuhito.service;

import java.util.Set;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;

/**
 * The org units that a client may write for.
 *
 * @param client the ID of the client
 * @param setting the name of the setting that names the org units
 * @param everywhere true when the client may write for the whole realm
 * @param orgUnitIds the IDs of the org units that the setting names, none when the client may write for the whole realm
 */
public record AllowedOrgUnits(String client, String setting, boolean everywhere, Set<OrgUnitId> orgUnitIds) {
}
