package net.exoego.keycloak.fuhito.rest;

import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.AssignmentKindCode;
import net.exoego.keycloak.fuhito.domain.CostCenterCode;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;
import net.exoego.keycloak.fuhito.domain.OccupationCode;
import net.exoego.keycloak.fuhito.domain.WorkLocationCode;
import net.exoego.keycloak.fuhito.service.MemberCriteria;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * The query parameters that keep some members of a list. The members of an org unit and the assignments across the
 * realm take the same ones. JAX-RS fills the fields by name.
 */
public class MemberFilterParams {

    @Parameter(ref = "occupation")
    @QueryParam("occupation")
    OccupationCode occupation;

    @Parameter(ref = "jobTitle")
    @QueryParam("jobTitle")
    JobTitleCode jobTitle;

    @Parameter(description = "The code of an assignment kind to keep.")
    @QueryParam("kind")
    AssignmentKindCode kind;

    @Parameter(
            description = "An employment status to keep.",
            schema = @Schema(ref = "EmploymentStatus"))
    @QueryParam("status")
    EmploymentStatus status;

    @Parameter(description = "True to keep only the people who work outside the legal entity that employs "
            + "them. The org unit then belongs to another legal entity, as `seconded` of a member says. False "
            + "to keep everyone else. The default is everyone.")
    @QueryParam("seconded")
    Boolean seconded;

    @Parameter(
            description = "The code of a work location to keep. It keeps the members whose work location "
                    + "that applies on the date is this one. That is the one of the assignment, else the one "
                    + "of its org unit, else the one of the nearest unit above it in the default hierarchy.")
    @QueryParam("workLocation")
    WorkLocationCode workLocation;

    @Parameter(
            description = "The code of a cost center to keep. It keeps the members whose cost center that "
                    + "applies on the date is this one. That is the one of the assignment, else the one of "
                    + "its org unit, else the one of the nearest unit above it in the default hierarchy.")
    @QueryParam("costCenter")
    CostCenterCode costCenter;

    MemberCriteria toCriteria() {
        return new MemberCriteria(occupation, jobTitle, kind, status, seconded, workLocation, costCenter);
    }
}
