package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.PersonSearch;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * The query parameters that pick the people of the realm and the date of their names. JAX-RS fills the fields by
 * name.
 */
public class PersonFilterParams {

    @Parameter(description = "The ID of a Keycloak user, to keep only the person that is linked to it.")
    @QueryParam("userId")
    UserId userId;

    @Parameter(description = "A text that the name or the phonetic name of the date in any language has, in any "
            + "case. A name of another date is not searched. For a person with a Keycloak user, also the first name "
            + "or the last name of the user. The username and the email of the user are not searched.")
    @QueryParam("q")
    String q;

    @Parameter(description = "A staff number that a period of service of the person has.")
    @QueryParam("staffNumber")
    StaffNumber staffNumber;

    @Parameter(description = "The date of the names. The default is today in the time zone of the realm. A date "
            + "before the first names of a person gets its first names.")
    @QueryParam("asOf")
    LocalDate asOf;

    PersonSearch toSearch() {
        return new PersonSearch(userId, q, staffNumber, asOf);
    }
}
