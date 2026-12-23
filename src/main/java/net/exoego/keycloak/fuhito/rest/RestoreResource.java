package net.exoego.keycloak.fuhito.rest;

import java.util.Map;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.ResourceType;
import net.exoego.keycloak.fuhito.domain.ChangeLogEntry.Change;
import net.exoego.keycloak.fuhito.service.OrgUnitAccess;
import net.exoego.keycloak.fuhito.service.RealmExport;
import net.exoego.keycloak.fuhito.service.RealmExportService;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 * The restore of an export into a realm with no data of the extension, or in place of its data.
 */
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(ref = Tags.BULK)
public class RestoreResource {

    /**
     * The resource type of a restore in the admin event log.
     */
    public static final ResourceType RESOURCE_TYPE = ResourceType.FUHITO_RESTORE;

    private final RequestContext context;
    private final RealmExportService service;
    private final RealmId realmId;
    private final OrgUnitAccess access;

    /**
     * Creates the resource for one request.
     *
     * @param context the request and its caller
     * @param service the restore of the realm
     * @param realmId the ID of the realm
     * @param access tells whether the caller may write for an org unit
     */
    public RestoreResource(RequestContext context, RealmExportService service, RealmId realmId,
            OrgUnitAccess access) {
        this.access = access;
        this.context = context;
        this.service = service;
        this.realmId = realmId;
    }

    @POST
    @Operation(
            operationId = "restore",
            summary = "Loads an export into a realm that has no data of the extension, or in place of its data.",
            description = "It needs the role `fuhito-restore`. The role `fuhito-manage` is not enough, because a "
                    + "restore can replace every row of the realm, and it sets what no other write sets, such as the "
                    + "announcement of a change order. "
                    + "Every row keeps its ID, so products that stored IDs find the same resources. The rows are "
                    + "written all or nothing. A row that is null, or a row with no value that its table needs, such "
                    + "as `attributes`, fails with 400 and `restore.bad_value`. So does a text longer than its column, "
                    + "or a value that breaks the rule of a write, such as a code, a name, or a text with spaces "
                    + "around it. So does a value that a write would store in another form, such as the language tag "
                    + "`JA` for `ja`, because a restore stores each value as it is. So does a time in another form "
                    + "than an export gives, such as a time with an offset in place of `Z`. So does a time in the "
                    + "future, because each time is of something that happened. So does a `validTo` that "
                    + "is not after the `validFrom` of its row, as in a write. So does an unknown choice, such as the "
                    + "`status` of terms, or names that break a rule of a write, such as a `primaryLanguage` that is "
                    + "not a key of `names`, or attributes of more than 64 KiB. So do attributes that break a rule of "
                    + "a write against the definitions of the export, in any row or version. These are a name with no "
                    + "definition, a value of another type such as `1e400` for `NUMBER`, a list for a definition "
                    + "with no `multiple` or a single value for one with it, a code that names no reference item of "
                    + "the export of the kind of the definition, and a missing value that the definition requires. "
                    + "Then `field` names the attribute, such as `attributes.beds`. So does a name with null in "
                    + "`attributes` that has a definition, with no `rule`, because a write stores the attributes "
                    + "without it. So does a `version` "
                    + "outside 1 to 9007199254740991, which leaves a write room to count it up. So does a row that "
                    + "names a reference "
                    + "item of another kind, such as a unit role as the grade of terms, or that breaks a rule between "
                    + "rows of a write, such as a row of an assignment that is not inside its period of service, a "
                    + "unit that "
                    + "other units follow and that has no end, or a manager who is the person. Then `rule` names the "
                    + "error of the write for the rule, such as `assignment.outside_period_of_service` or "
                    + "`attribute.unknown`, when the write has one. An empty text, a text of "
                    + "only spaces, or an empty array in a row fails with 400 and `invalid.blank`, as in a write. A "
                    + "text with NUL (U+0000) or half of a surrogate pair fails with 400 and `invalid.character`, "
                    + "as in a write. The error names the list, the `id` of the row, and the field. A document that "
                    + "gives one key twice in one object fails with 400 and `invalid.duplicate_key`, as in a write. "
                    + "A key that the document does not have fails with 400 and `invalid.unknown_key`, as in a "
                    + "write. A value of another JSON type than its field fails with 400 and `invalid.type`, as in "
                    + "a write, such as `\"true\"` or `null` for `active`. A whole number outside the range of its "
                    + "field fails with 400 and `invalid.out_of_range`, as in a write, such as `2147483648` for "
                    + "`displayOrder`. A number whose exponent is too large or too small to read fails with 400 and "
                    + "`invalid.number`, as in a write. A date in another form or outside the range of dates fails "
                    + "with 400 and `invalid.date`, and a date that is empty or only spaces fails with 400 and "
                    + "`invalid.blank`, as in a write. An ID in another form than the text of a UUID in lower case, "
                    + "as the extension makes every ID, fails with 400 and `invalid.id`, and an empty one fails with "
                    + "400 and `invalid.blank`, as in a write. These errors name the key with its path "
                    + "in the document, such as "
                    + "`orgUnits[0].versions[0].names.ja`. They have no list and no `id`, because the document is "
                    + "not read yet. A row may have "
                    + "an empty list of its own rows, such as `parents`. Two rows with the same ID or the same unique "
                    + "key, such as the `code` of a hierarchy, the `number` of a change order, or the user of a "
                    + "person, fail with 400 and `restore.duplicate`. Two rows that must not be valid on the same "
                    + "date, such as two versions of one org unit, fail with 400 and `restore.overlap`. These errors "
                    + "also name the `other` row. A row that breaks a rule of the database that the restore did not "
                    + "find, for example because another write stored the same row at the same time, fails with 409 "
                    + "and `restore.conflict`, with the name of the rule in `constraint`. A username of a person or of "
                    + "a change order must name a user of this realm. An org unit names its Keycloak organization by alias, and the restore asks for "
                    + "the permission to manage it.")
    @Parameter(ref = "changeOrder")
    @APIResponse(
            responseCode = "200",
            description = "The number of rows of each list.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(type = SchemaType.OBJECT, additionalProperties = Integer.class)))
    @BadRequest
    @ApiErrors
    @RestoreOnly
    public Map<String, Integer> restoreRealm(
            RealmExport body,
            @Parameter(
                    description = "True to delete every row of the extension in the realm first, for data that was "
                            + "removed or changed by mistake. The change log stays. Without it, a realm with data is "
                            + "refused.",
                    schema = @Schema(defaultValue = "false"))
            @QueryParam("replace") boolean replace) {
        context.requireRestore();
        return Calls.runOperation(context, "restore.conflict", () -> {
            access.requireWholeRealm();
            Map<String, Integer> counts = service.restoreRealm(body, replace, context::requireManageOrganization);
            context.recordChange(replace ? Change.UPDATE : Change.CREATE, RESOURCE_TYPE, realmId.value(),
                    "fuhito/restore", counts);
            return counts;
        });
    }
}
