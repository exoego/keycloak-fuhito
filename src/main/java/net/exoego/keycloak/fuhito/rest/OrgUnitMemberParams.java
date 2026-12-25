package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.service.MemberCriteria;
import net.exoego.keycloak.fuhito.service.MemberQuery;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * The query parameters that say which members of an org unit a list is of. JAX-RS fills the fields by name.
 */
public class OrgUnitMemberParams {

    @Parameter(ref = "orgUnitAsOf")
    @QueryParam("asOf")
    LocalDate asOf;

    @Parameter(ref = "hierarchy")
    @QueryParam("hierarchy")
    HierarchyCode hierarchy;

    @Parameter(
            description = "True to also take the members of every unit below.",
            schema = @Schema(defaultValue = "false"))
    @QueryParam("includeDescendants")
    boolean includeDescendants;

    MemberQuery toQueryKeeping(MemberCriteria criteria) {
        return new MemberQuery(asOf, includeDescendants, hierarchy, null, null, null, criteria);
    }
}
