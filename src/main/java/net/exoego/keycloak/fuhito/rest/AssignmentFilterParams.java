package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.service.MemberCriteria;
import net.exoego.keycloak.fuhito.service.MembershipService;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * The query parameters that say which assignments across the realm a list is of. JAX-RS fills the fields by name.
 */
public class AssignmentFilterParams {

    @Parameter(description = "The ID of an org unit to keep. The units below do not count.")
    @QueryParam("orgUnitId")
    OrgUnitId orgUnitId;

    @Parameter(ref = "asOf")
    @QueryParam("asOf")
    LocalDate asOf;

    MembershipService.AssignmentQuery toQueryKeeping(MemberCriteria criteria) {
        return new MembershipService.AssignmentQuery(orgUnitId, asOf, criteria);
    }
}
