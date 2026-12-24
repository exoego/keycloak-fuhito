package net.exoego.keycloak.fuhito.rest;

import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.EmploymentSearch;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * The query parameters that pick the employments of the realm. JAX-RS fills the fields by name.
 */
public class EmploymentFilterParams {

    @Parameter(description = "A staff number to keep. With `employerId` or `externalEmployer`, it finds one "
            + "employment at most.")
    @QueryParam("staffNumber")
    StaffNumber staffNumber;

    @Parameter(ref = "employerId")
    @QueryParam("employerId")
    OrgUnitId employerId;

    @Parameter(ref = "externalEmployer")
    @QueryParam("externalEmployer")
    ExternalEmployerCode externalEmployer;

    @Parameter(description = "The ID of the person, to keep.")
    @QueryParam("personId")
    PersonId personId;

    EmploymentSearch toSearch() {
        return new EmploymentSearch(staffNumber, employerId, externalEmployer, personId);
    }
}
