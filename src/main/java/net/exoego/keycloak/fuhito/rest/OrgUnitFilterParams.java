package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;

import jakarta.ws.rs.QueryParam;
import net.exoego.keycloak.fuhito.domain.HierarchyCode;
import net.exoego.keycloak.fuhito.domain.OrgUnitCode;
import net.exoego.keycloak.fuhito.domain.UnitCategories;
import net.exoego.keycloak.fuhito.domain.UnitTypeCode;
import net.exoego.keycloak.fuhito.service.OrgUnitQuery;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * The query parameters that pick the org units of a date. JAX-RS fills the fields by name.
 */
public class OrgUnitFilterParams {

    @Parameter(
            description = "A part of the name, of the short name, or of the phonetic name, in any language, "
                    + "with no regard to case.")
    @QueryParam("q")
    String q;

    @Parameter(description = "The code of the unit on the date.")
    @QueryParam("code")
    OrgUnitCode code;

    @Parameter(description = "The code of the unit type.")
    @QueryParam("unitType")
    UnitTypeCode unitType;

    @Parameter(ref = "unitCategory")
    @QueryParam("unitCategory")
    UnitCategories categories;

    @Parameter(
            description = "True for the units with no parent in `hierarchy` only, the roots. A rollup unit is "
                    + "not in the default hierarchy, so it is no root there. In a hierarchy other than the "
                    + "default one, a root also has a child in it.",
            schema = @Schema(defaultValue = "false"))
    @QueryParam("roots")
    boolean roots;

    @Parameter(
            description = "The code of the hierarchy of `roots` and of the parents that a list gives. The default "
                    + "is the hierarchy `default`.")
    @QueryParam("hierarchy")
    HierarchyCode hierarchy;

    @Parameter(ref = "asOf")
    @QueryParam("asOf")
    LocalDate asOf;

    /**
     * Makes the search of the request.
     *
     * @param date the date of the request after the check of what the caller may read
     * @return the search
     */
    OrgUnitQuery toQuery(LocalDate date) {
        return new OrgUnitQuery(q, code, unitType, categories, roots, hierarchy, date);
    }
}
