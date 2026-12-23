package net.exoego.keycloak.fuhito.rest;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import net.exoego.keycloak.fuhito.domain.ChangeOrder;
import net.exoego.keycloak.fuhito.domain.ChangeOrderId;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ChangeOrderValues;
import net.exoego.keycloak.fuhito.service.ExternalIdLists;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A change order in requests and responses.
 */
@Schema(name = "ChangeOrder", requiredProperties = {"title", "effectiveDate"})
public record ChangeOrderRepresentation(
        @Schema(
                description = "The ID of the order. A write of a stored order with another ID fails with 400 and "
                        + "`invalid.value_fixed`.",
                readOnly = true)
        ChangeOrderId id,
        @Schema(description = "The version of the order. A new order has 1. Each write counts it up by one, also a "
                + "change of an ID of another system. A write of a stored order sends the version that the caller "
                + "read. A create needs none.")
        Long version,
        @Schema(
                description = "The number that the legal entity gives to the order.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String number,
        @Schema(
                description = "A code for the kind of order that the realm chooses.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$")
        String kind,
        @Schema(maxLength = 255)
        String title,
        @Schema(description = "A longer text.", maxLength = 4000)
        String note,
        @Schema(description = "The date when the order was issued.")
        LocalDate orderDate,
        @Schema(
                description = "The date from which the changes are true. Once the order is announced or an entry of "
                        + "the change log names it, a write with another value fails with 409 and "
                        + "`change_order.value_fixed`.")
        LocalDate effectiveDate,
        @Schema(description = "The ID of the Keycloak user who approved the order. The extension checks only that "
                + "the realm has the user. It does not ask the user. Once the order is announced or an entry of the "
                + "change log names it, a write with another value fails with 409 and `change_order.value_fixed`.")
        String approverUserId,
        @Schema(description = "The ID of the Keycloak user who asked for the order. Once the order is announced or "
                + "an entry of the change log names it, a write with another value fails with 409 and "
                + "`change_order.value_fixed`.")
        String requesterUserId,
        @Schema(description = "A reference to the order in another system.", maxLength = 255)
        String externalReference,
        @Schema(description = "The ID of the org unit that the order is for. An order without it is for the whole "
                + "realm.")
        OrgUnitId orgUnitId,
        @Schema(
                description = "When the order was stored, in UTC. A write of a stored order with another value fails "
                        + "with 400 and `invalid.value_fixed`.",
                format = "date-time",
                readOnly = true)
        String createdAt,
        @Schema(
                description = "When the order was announced, in UTC. It is absent until someone records the "
                        + "announcement. The extension hides nothing with it. An application can hide the planned "
                        + "changes of an order that has none. `POST /change-orders/{id}/announce` sets it. A write of "
                        + "a stored order with another value fails with 400 and `invalid.value_fixed`.",
                format = "date-time",
                readOnly = true)
        String announcedAt,
        @Schema(
                description = "The ID of the Keycloak user who recorded the announcement. A write of a stored order "
                        + "with another value fails with 400 and `invalid.value_fixed`.",
                readOnly = true)
        String announcedByUserId,
        @Schema(
                description = "The ID of the order in the system that `source` names. A write stores it as the ID of "
                        + "that system, in place of the one that the system had. A read gives every ID in "
                        + "`externalIds`.",
                maxLength = 255,
                writeOnly = true)
        String externalId,
        @Schema(
                description = "The name of the system of `externalId`. An order keeps no system that made it, so a "
                        + "create or a write of a stored order with this and no `externalId` fails with 400 and "
                        + "`invalid.value_fixed`.",
                maxLength = 64,
                pattern = "^[A-Za-z0-9][A-Za-z0-9_.-]*$",
                writeOnly = true)
        String source,
        @Schema(
                description = "Every ID that a system has for the order, by system. A write of a stored order with "
                        + "another list fails with 400 and `invalid.value_fixed`.",
                readOnly = true)
        List<ExternalIdPairRepresentation> externalIds) implements Versioned {

    // The fields that only a response fills.
    static final List<String> READ_ONLY = List.of("id", "createdAt", "announcedAt", "announcedByUserId",
            "externalIds");

    static ChangeOrderRepresentation ofOrder(ChangeOrder order, ExternalIdLists ids) {
        return new ChangeOrderRepresentation(order.id(), order.version(), order.number(),
                order.kind(), order.title(), order.note(), order.orderDate(), order.effectiveDate(),
                KeycloakId.textOf(order.approverUserId()), KeycloakId.textOf(order.requesterUserId()),
                order.externalReference(), order.orgUnitId(),
                order.createdAt().toString(), Objects.toString(order.announcedAt(), null),
                KeycloakId.textOf(order.announcedByUserId()),
                null, null, ExternalIdPairRepresentation.ofIds(ids.ofResource(order.id(), null)));
    }

    ChangeOrderValues toValues() {
        return new ChangeOrderValues(number, kind, title, note, orderDate, effectiveDate,
                KeycloakId.ofText(approverUserId, UserId::new), KeycloakId.ofText(requesterUserId, UserId::new),
                externalReference, orgUnitId);
    }
}
