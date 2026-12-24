package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.service.PeriodOfServiceQuery;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * The query parameters that pick the periods of service of the realm. JAX-RS fills the fields by name.
 */
public class PeriodOfServiceFilterParams {

    @Parameter(description = "A staff number to keep.")
    @QueryParam("staffNumber")
    StaffNumber staffNumber;

    @Parameter(ref = "employerId")
    @QueryParam("employerId")
    OrgUnitId employerId;

    @Parameter(ref = "externalEmployer")
    @QueryParam("externalEmployer")
    ExternalEmployerCode externalEmployer;

    @Parameter(description = "A date to keep the periods of service that hold on it. Leave it out for every date.")
    @QueryParam("asOf")
    LocalDate asOf;

    @Parameter(
            description = "The earliest contract end to keep. It is the `contractEndDate` of the terms on "
                    + "`asOf`, or on today in the time zone of the realm when `asOf` is left out.")
    @QueryParam("contractEndFrom")
    LocalDate contractEndFrom;

    @Parameter(description = "The first date after the latest contract end to keep.")
    @QueryParam("contractEndTo")
    LocalDate contractEndTo;

    PeriodOfServiceQuery toQuery(LocalDate today) {
        return new PeriodOfServiceQuery(staffNumber, employerId, externalEmployer, asOf, contractEndFrom,
                contractEndTo, today);
    }
}
