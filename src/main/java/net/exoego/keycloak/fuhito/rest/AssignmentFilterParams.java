package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.AssignmentKindCode;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.OccupationCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.service.MembershipService;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * The query parameters that pick the assignments of a date. JAX-RS fills the fields by name.
 */
public class AssignmentFilterParams {

    @Parameter(description = "The ID of an org unit to keep. The units below do not count.")
    @QueryParam("orgUnitId")
    OrgUnitId orgUnitId;

    @Parameter(ref = "jobTitle")
    @QueryParam("jobTitle")
    JobTitleCode jobTitle;

    @Parameter(ref = "occupation")
    @QueryParam("occupation")
    OccupationCode occupation;

    @Parameter(description = "The code of an assignment kind to keep.")
    @QueryParam("kind")
    AssignmentKindCode kind;

    @Parameter(ref = "asOf")
    @QueryParam("asOf")
    LocalDate asOf;

    MembershipService.AssignmentQuery toQuery() {
        return new MembershipService.AssignmentQuery(orgUnitId, jobTitle, occupation, kind, asOf);
    }
}
