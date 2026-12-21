package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import net.exoego.keycloak.fuhito.domain.CodeKind;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItemCode;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import net.exoego.keycloak.fuhito.service.QualificationValues;
import net.exoego.keycloak.fuhito.service.QualificationView;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A qualification in requests and responses.
 */
@Schema(name = "Qualification", requiredProperties = {"kind", "validFrom"})
public record QualificationRepresentation(
        @Schema(
                description = "The ID of the qualification. A write of a stored qualification with another ID fails "
                        + "with 400 and `invalid.value_fixed`.",
                readOnly = true)
        QualificationId id,
        @Schema(description = "The version of the qualification. A new qualification has 1. Each write counts it up "
                + "by one, also a change of an ID of another system. A write of a stored qualification sends the "
                + "version that the caller read. A create needs none.")
        Long version,
        @Schema(
                description = "The ID of the person. A request to add takes this, `userId`, or both. Both must name "
                        + "the same person, or the request fails with 400 and `invalid.mismatch`. The person never "
                        + "changes. A write of a stored qualification with another person fails with 400 and "
                        + "`invalid.value_fixed`.")
        PersonId personId,
        @Schema(
                description = "The ID of the Keycloak user that the person is linked to. A request to add can give "
                        + "it in place of `personId`. The person of the user is then used, and created when the user "
                        + "has none. A read of a person with a user has both, and a request to add made from a read "
                        + "works. With `personId`, the user must be the one of that person. A write of a stored "
                        + "qualification with a user that is not the one of its person fails with 400 and "
                        + "`invalid.value_fixed`.")
        String userId,
        @Schema(description = "The code of the qualification kind.")
        String kind,
        @Schema(description = "The number of the license or certificate.", maxLength = 255)
        String number,
        @Schema(description = "The first date on which the qualification is valid.")
        LocalDate validFrom,
        @Schema(
                description = "The first date on which it is no longer valid. It is missing for no end.")
        LocalDate validTo,
        @Schema(description = "Free values that the realm defines.")
        Map<String, Object> attributes,
        @Schema(
                description = "The ID of the qualification in the system that `source` names. A write stores it as the "
                        + "ID of that system, in place of the one that the system had. A read gives every ID in "
                        + "`externalIds`.",
                maxLength = 255,
                writeOnly = true)
        String externalId,
        @Schema(
                description = "The name of the system that made the qualification. A create sets it, and it never "
                        + "changes. With `externalId`, it names the system of that ID. Without it, a write of a stored "
                        + "qualification with another value fails with 400 and `invalid.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String source,
        @Schema(
                description = "Every ID that a system has for the qualification. The one of `source` comes first, then "
                        + "the others by system. A write of a stored qualification with another list fails with 400 "
                        + "and `invalid.value_fixed`.",
                readOnly = true)
        List<ExternalIdPairRepresentation> externalIds) implements Versioned {

    // The fields that only a response fills.
    static final List<String> READ_ONLY = List.of("id", "externalIds");

    static QualificationRepresentation ofView(QualificationView view, ExternalIdLists ids) {
        var q = view.qualification();
        return new QualificationRepresentation(q.id(), q.version(), q.personId(),
                KeycloakId.textOf(q.userId()), RefItemCode.textOf(view.kind()), q.number(), q.period().from(),
                q.period().to(),
                q.attributes(), null,
                SourceSystem.textOf(q.source()),
                ExternalIdPairRepresentation.ofIds(ids.ofResource(q.id(), q.source())));
    }

    QualificationValues toValues(PersonId person) {
        return new QualificationValues(person, CodeKind.QUALIFICATION.ofOptionalField("kind", kind), number, validFrom,
                validTo, attributes, ExternalId.ofOptionalField("externalId", externalId),
                SourceSystem.ofOptionalField("source", source));
    }
}
