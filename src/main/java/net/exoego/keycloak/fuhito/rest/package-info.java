/**
 * The admin REST API.
 */
@OpenAPIDefinition(
        info = @Info(
                title = "keycloak-fuhito admin REST API",
                summary = "Organization structure and its history for each Keycloak realm.",
                version = "0.1.0",
                description = """
                        The API has no release yet and can still change.

                        Dates have the form `YYYY-MM-DD`, from `0001-01-01` to `9999-12-31`.
                        A date in another form or outside that range fails with 400 and `invalid.date`, which names
                        the field. This holds for every date of a write, of an import, of a restore, and of a query,
                        such as `asOf`.
                        A period includes its `validFrom` date and does not include its `validTo` date.

                        An ID that the extension makes is the text of a UUID in lower case, such as
                        `9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e`. An ID in another form fails with 400 and
                        `invalid.id`, which names the field and the value. This holds for every such ID of a write,
                        of an import, of a restore, and of a query, such as `orgUnitId`. Such an ID in a path gets
                        404, as an ID that names nothing does. The ID of a Keycloak user, organization, or realm can
                        have another form, and the `resourceId` of the change log can name a realm.

                        A response leaves out every field that has no value.
                        For example, an org unit with no end date has no `validTo` field.

                        A text in the body of a write must not be empty or only spaces. This holds for every field,
                        also for a name and for a text in `attributes`. Such a text fails with 400 and
                        `invalid.blank`, which names the field. An empty array fails in the same way, also a list
                        in `attributes`. A field that is left out or null has no value.

                        A write stores a text as it is sent and strips nothing, so a read gives back the same text.
                        A text that starts or ends with white space fails with 400 and `invalid.surrounding_space`,
                        which names the field. White space is what `String.strip()` of Java removes, so a tab, a
                        line break, and the full-width space count, and a no-break space does not. So `" Sales "`,
                        `"山田太郎　"`, and `"line 1\\nline 2\\n"` fail. This holds for the names (`name`,
                        `shortName`, `phoneticName`) of org units, people, reference items, and kinds of reference
                        data, the `name` of a hierarchy, the `title` and the `externalReference` of a change order,
                        the `number` of a qualification, `timeZone` and `dayStart`, `externalId`, and the values of
                        attributes of the type `STRING`, also in an import. A search such as `q` ignores the spaces
                        around it, as it stores nothing.

                        The database cannot store NUL (U+0000) or half of a surrogate pair, such as `"\\ud800"`.
                        A text with one fails with 400 and `invalid.character`, which names the field and the code
                        point. This holds for every text of every write, also for a key in `attributes`. Other
                        characters, such as emoji and combining marks, are stored as sent, apart from the next rule.

                        A name, `externalId`, and the `name` of an attribute definition take no hidden character. One
                        fails with 400 and `invalid.hidden_character`, which names the field and the code point.
                        Hidden characters are the control characters, every line break, and the format characters of
                        Unicode (the category Cf), such as a zero-width space. The names are the ones of the rule on
                        white space above, with the `title` of a change order and the `number` of a qualification.
                        They take U+200C and U+200D, because names in some scripts need them. `externalId` must also
                        be in the Unicode form NFC, or it fails with 400 and `invalid.not_nfc`. No write changes a
                        text to NFC.

                        A name and a value can hold HTML. An application that shows them escapes them.

                        A body that gives one key twice in one object fails with 400 and `invalid.duplicate_key`,
                        which names the key with its path, such as `names.ja` or `orgUnits[1].names.ja`. No value
                        is dropped. This holds for every body, also for an import, a restore, and the steps of a
                        reorganization.

                        A key that a body does not have fails with 400 and `invalid.unknown_key`, which names the
                        key with its path, such as `names.ja.shortname` or `steps[1].nmae`. The case of each letter
                        counts. No key is ignored. This holds for every body, also for an import, a restore, and the
                        steps of a reorganization. The keys of `attributes` are the names of attributes, which their
                        definitions check.

                        A value of another JSON type than its field fails with 400 and `invalid.type`. The error
                        names the field with its path in `field`, such as `displayOrder` or `steps[0].names.ja.name`,
                        and the type of the field in `type`. The types are the ones of this document, `string`,
                        `integer`, `number`, `boolean`, `object`, and `array`. No value is converted. So `"3"`, `3.7`,
                        and `3.0` fail for an `integer`, `"true"` and `1` fail for a `boolean`, and `123` fails for a
                        `string`. A `number` takes a whole number too, and `80.0` is the same number as `80`. `null`
                        is no value, except for `dryRun` of an import and the flags and the `displayOrder` of the
                        rows of a restore, which fail with `null`. This holds for every body, also for an import, a
                        restore, and the steps of a reorganization. The values in `attributes` keep their JSON type,
                        and their definitions check them.

                        A whole number outside the range of its field fails with 400 and `invalid.out_of_range`. The
                        error names the field with its path in `field`, such as `displayOrder` or
                        `refItems[0].displayOrder`, and the limits in `min` and `max`. A field of the format `int32`
                        takes a number from -2147483648 to 2147483647, and a field of the format `int64` takes a
                        number from -9223372036854775808 to 9223372036854775807. The columns of the database have the
                        same range, so every number that a field takes can be stored. A number with more than 1000
                        characters fails with 400 and `invalid.too_long`, which names the field and the `max`,
                        whatever the field. This holds for every body, also for an import, a restore, and the steps
                        of a reorganization. A percentage has its own rule and fails with `invalid.percent`.

                        A decimal number is read as it is written, also in a row of an import, and is not rounded to
                        a 64-bit floating point number first. So `50.000000000000001` for a percentage fails with
                        `invalid.percent`, and is not stored as 50. A number whose exponent is too large or too small
                        to read, such as `1e9999999999`, fails with 400 and `invalid.number`, which names the field
                        with its path and the number in `value`, whatever the field. A value of the type `NUMBER` in
                        `attributes` must be a number that a 64-bit floating point number (IEEE 754 double, the
                        number of JavaScript) gives back as the same number. Such a number has at most 17
                        significant digits and is at most 1.7976931348623157e308 in size. Every number with at most
                        15 significant digits from 1e-307 to 1e308 in size fits, and so do 0 and every whole number
                        from -9007199254740992 to 9007199254740992. Another number, such as `1e400`, `1e-400`,
                        `50.000000000000001`, or `9007199254740993`, fails with `attribute.bad_value`. A number that
                        fits is stored as sent, and a read gives back the same number.

                        Each operation lists the query parameters that it takes. A request with another query
                        parameter fails with 400 and `invalid.unknown_parameter`, which names the parameter in
                        `field`. The case of each letter counts, so `asof` is not `asOf`. A request that gives one
                        query parameter twice fails with 400 and `invalid.parameter_twice`. No value is dropped.
                        A query parameter of the type `integer` has the form of a whole number of JSON, with only the
                        digits 0 to 9, `-` in front for a negative number, and no `0` in front of another digit.
                        Another value fails with 400 and `invalid.type`, which names the parameter in `field` and has
                        `integer` in `type`. So `abc`, `1.5`, `+5`, `05`, `５`, a value with a space around it, and
                        an empty value fail. A number outside the `minimum` and the `maximum` of the parameter, or
                        else outside the range of its format, fails with 400 and `invalid.out_of_range`, which names
                        the parameter and the limits in `min` and `max`. So `max` takes a number from 0 to 1000 and
                        `first` a number from 0, and no number is read as another one. A query parameter of the type
                        `boolean` takes only `true` or `false`, in lower case as in JSON. Another value fails with
                        400 and `invalid.type`, which names the parameter in `field` and has `boolean` in `type`. So
                        `True`, `1`, `yes`, an empty value, and a name with no value, such as `?dryRun`, fail. A
                        query parameter of the type `string` with an empty value, with no value, or with only spaces
                        fails with 400 and `invalid.blank`, which names the parameter, as such a text in a body does.
                        This holds for a date such as `asOf`, for a cursor such as `after`, and for `changeOrder`. A
                        parameter that is left out has no value. These checks come after Keycloak checks the token,
                        and before the roles of the extension. So a caller without the role gets 400 for such a
                        query, and 403 for any other query.

                        Every request first checks its `Accept-Language` header by RFC 9110 and RFC 4647. Each
                        element of the list is a basic language range, such as `ja` or `en-US`, or `*`, with at most
                        a `q` from 0 to 1 that has at most three digits after the point. A header in another form
                        fails with 400 and `invalid.header`, which names `Accept-Language` in `field` and the bad
                        element in `value`. So `ja;q=2`, `ja;q=.5`, `ja;q=0.5555`, `en_US`, and `ja;level=1` fail.
                        `Q=0.5` is the same as `q=0.5`, and spaces can go around `;` and `,`. An empty element, as in
                        `ja, , en`, is ignored. The message of this error is in English. The tag with the highest `q`
                        above 0 other than `*`, the first one on a tie, gives the language of the names and of the
                        messages. Messages exist in English and Japanese, and any other language, or a request with
                        no such tag, gets English. The check comes after Keycloak checks the token, and before the
                        query and the roles of the extension.

                        A write that names one thing in two ways, such as a unit of a reorganization step by `id` and
                        by `unitRef`, fails with 400 and `invalid.twice`. The error names the two fields in `field`
                        and `otherField`. No value is dropped. An employer named by `employerId` and by
                        `externalEmployer` fails with `period_of_service.employer_twice`.

                        A read that gives two values that do not go together, such as `asOf` and `all=true`, fails
                        with 400 and `invalid.not_together`. The error names the two in `field` and `otherField`.
                        No value is dropped.

                        A person ID and a user ID are two names of one person, and a read has both when the person
                        has a user. So a create can name a person by `personId`, by `userId`, or by both, and the
                        same holds for `managerPersonId` and `managerUserId`. Two IDs that do not name the same person
                        fail with 400 and `invalid.mismatch`, which names the two fields in `field` and `otherField`.

                        The `maxLength` of a text counts characters, as the database does, so an emoji is one
                        character. A longer text fails with 400. A text with no other rule, such as
                        `externalReference`, fails with `invalid.too_long`, which names the field and the `max`.

                        A read of the org structure needs the role `fuhito-view-structure`. Every other read needs
                        `fuhito-view-people`. A write needs `fuhito-manage`. A restore needs `fuhito-restore`,
                        and an erase of the data of a person needs `fuhito-erase`. The roles are in the client
                        `realm-management` of the realm.

                        A write names a system with `source`. A write that uses a system also needs the realm to list
                        that system for the client of the caller. The list is the realm attribute
                        `fuhito.sources.{clientId}`, or `fuhito.masterSources.{clientId}` for a client of the master
                        realm, with a space between the names. A write uses a system when it creates a resource with
                        `source`, when it gives a resource an `externalId` that the resource does not have, when it
                        removes an ID, and when a row of an import has no `id` or names another thing by an external
                        ID. A write for a system that is not in the list gets 403 with `source.not_allowed`, which
                        names the system in `source`, the client in `client`, and the realm attribute in `setting`. A
                        write that gives only what is stored uses no system, and neither does a restore.

                        A request also needs the realm to name org units for the client of the caller. The realm
                        attribute `fuhito.allowedOrgUnits.{clientId}`, or `fuhito.masterAllowedOrgUnits.{clientId}`
                        for a client of the master realm, has IDs of org units with a space between them, or `*` for
                        the whole realm. The org units below them in the default hierarchy count too. A client with no
                        such attribute gets 403 for every read and every write.

                        A read gives only what belongs to these org units, and the org units above them. A person is
                        visible with an assignment there that holds today or later, or with no assignment that holds
                        today or later. A read of one thing outside gets the same 404 as one that does not exist, and
                        no response tells that something is left out. An export needs the whole realm.

                        A write about a person needs every org unit where the person
                        has an assignment that holds today or later. A write outside these org units gets 403 with
                        `org_unit.not_allowed`, which names the org unit in `orgUnitId`, the client in `client`, and
                        the realm attribute in `setting`. In an import, it is an error of the row.

                        A write belongs to a change order when its request has the query parameter `changeOrder`.

                        A write of a stored resource names the `version` of the resource that the caller read.
                        It is in the body, or in the query of a `DELETE`. A write with no version fails with 400 and
                        `version.required`. When the resource changed since the read, the write fails with 409 and
                        `version.conflict`, and the values of the error have the current version.

                        Some fields of a stored resource never change, such as the code of a hierarchy and the
                        person of a qualification. A write of the resource can leave them out, or give the stored
                        values, as a read has them. Another value fails with 400 and `invalid.value_fixed`, which
                        names the field.

                        A read is the body of a write, so a write of a stored resource takes the fields that only a
                        response fills. The schemas mark them `readOnly`, such as `id`, `name`, and `externalIds`.
                        They change nothing. The body can leave them out, or give the values of a read of the
                        resource in the language of the request. A field of a period, such as `validTo`, has the value
                        of the period that holds on `validFrom` of the body. Without `validFrom`, the names of a
                        reference item are the ones of today. A read leaves out a flag that is false, such as
                        `actingHead`, so false is the same as no flag. Another value fails with 400 and
                        `invalid.value_fixed`, which names the field. The parent and the effective work location and
                        cost center of an org unit can differ between the dates of its details. So a write of the
                        unit takes the values of any date of the details that it replaces.

                        A failed request writes nothing.
                        """,
                license = @License(name = "Apache License, Version 2.0", identifier = "Apache-2.0")),
        externalDocs = @ExternalDocumentation(
                description = "How the extension plugs into Keycloak",
                url = "https://github.com/exoego/keycloak-fuhito/blob/main/docs/keycloak-integration.md"),
        servers = @Server(
                url = "{baseUrl}/admin/realms/{realm}/fuhito",
                variables = {
                    @ServerVariable(name = "baseUrl", defaultValue = "http://localhost:8080",
                            description = "The base URL of Keycloak."),
                    @ServerVariable(name = "realm", defaultValue = "master", description = "The name of the realm.")
                }),
        security = @SecurityRequirement(name = "bearer"),
        tags = {
            @Tag(name = Tags.GENERAL, description = "The version and the hierarchies."),
            @Tag(name = Tags.REF_ITEMS,
                    description = "The lists that a realm defines, such as unit types and occupations, and the "
                            + "definitions of free attributes."),
            @Tag(name = Tags.ORG_UNITS, description = "Org units, their tree on a date, and their history."),
            @Tag(name = Tags.EMPLOYMENTS, description = "Employments of people, each with its periods of service."),
            @Tag(name = Tags.PERIODS_OF_SERVICE,
                    description = "Periods of service of people, with their terms over time."),
            @Tag(name = Tags.ASSIGNMENTS, description = "Assignments of periods of service to org units."),
            @Tag(name = Tags.REPORTING_LINES, description = "Links from an assignment to a manager."),
            @Tag(name = Tags.UNIT_ROLES,
                    description = "Roles of periods of service over org units that are not membership."),
            @Tag(name = Tags.QUALIFICATIONS, description = "Licenses and certificates of people."),
            @Tag(name = Tags.PEOPLE, description = "The people that the realm knows, with or without a Keycloak user."),
            @Tag(name = Tags.USERS, description = "What is stored about one user."),
            @Tag(name = Tags.CHANGE_ORDERS,
                    description = "Approved instructions that cause changes, and the log of every write."),
            @Tag(name = Tags.BULK, description = "Many rows in one request."),
            @Tag(name = Tags.KEYCLOAK,
                    description = "The sync from user attributes.")
        },
        components = @Components(
                schemas = {
                    @Schema(name = "RefKind", implementation = RefKind.class,
                            description = "The kinds of reference items. Each realm defines its own items for each kind."),
                    @Schema(name = "EmploymentStatus", implementation = EmploymentStatus.class,
                            description = "Whether a person works during a period of a period of service."),
                    @Schema(name = "ReportingKind", implementation = ReportingLine.LineKind.class,
                            description = """
                                    `SOLID` is the main manager. An assignment has at most one at a time.
                                    `DOTTED` is a further manager, for example of a project.
                                    """)
                },
                responses = {
                    @APIResponse(name = "BadRequest",
                            description = """
                                    A value in the request is bad.
                                    An `Accept-Language` header that is not in the form of RFC 9110 gets
                                    `invalid.header`, with the message in English.
                                    A query parameter that the operation does not take gets
                                    `invalid.unknown_parameter`, and one given twice gets `invalid.parameter_twice`.
                                    A query parameter of the type `integer` that is no whole number in the form of
                                    JSON gets `invalid.type`, and one outside its limits gets
                                    `invalid.out_of_range`. A query parameter of the type `boolean` other than
                                    `true` or `false` gets `invalid.type`. A query parameter of the type `string`
                                    that is empty or only spaces gets `invalid.blank`.
                                    In a write, an empty text, a text of only spaces, or an empty array gets
                                    `invalid.blank`. A text with white space at its start or end gets
                                    `invalid.surrounding_space`. A text with NUL or half of a surrogate pair gets
                                    `invalid.character`. A name or an external ID with a hidden character gets
                                    `invalid.hidden_character`, and an external ID that is not in NFC gets
                                    `invalid.not_nfc`. A body that gives one key twice in one object gets
                                    `invalid.duplicate_key`, and a body with a key that it does not have gets
                                    `invalid.unknown_key`. A value of another JSON type than its field gets
                                    `invalid.type`. A whole number outside the range of its field gets
                                    `invalid.out_of_range`, a number with more than 1000 characters gets
                                    `invalid.too_long`, and a number whose exponent is too large or too small to
                                    read gets `invalid.number`. A write that names one thing in two ways gets
                                    `invalid.twice`. A create with a person ID and a user ID that do not name the
                                    same person gets `invalid.mismatch`. A write of a stored resource with another
                                    value of a field that never changes, of a field that only a response fills, or
                                    of a field that the write does not change, gets `invalid.value_fixed`. So does a
                                    write with `source` and no `externalId` of a resource that keeps no system that
                                    made it. A read with two values that do not go together gets
                                    `invalid.not_together`.
                                    """,
                            content = @Content(mediaType = "application/json",
                                    schema = @Schema(implementation = ErrorRepresentation.class))),
                    @APIResponse(name = "Unauthorized", description = "The request has no valid token."),
                    @APIResponse(name = "Forbidden",
                            description = """
                                    The caller lacks the permission.
                                    A write for a system that the realm does not list for the client of the caller
                                    gets it with `source.not_allowed`.
                                    A write for an org unit that the realm does not name for the client gets it with
                                    `org_unit.not_allowed`. So does every request of a client for which the realm
                                    names no org unit.
                                    """),
                    @APIResponse(name = "NotFound", description = "The target does not exist in the realm.",
                            content = @Content(mediaType = "application/json",
                                    schema = @Schema(implementation = ErrorRepresentation.class))),
                    @APIResponse(name = "Conflict",
                            description = """
                                    The request conflicts with existing data.
                                    A write with an old version gets it with `version.conflict`.
                                    A realm with no usable time zone also gets this status on every request.
                                    A write that uses a system gets it with `source.setting_invalid` when the realm
                                    attribute with the systems of the client is no list of names of systems.
                                    A request gets it with `org_unit.setting_invalid` when the realm attribute with the
                                    org units of the client has a part that is no ID.
                                    A request that conflicted with another write at the same time gets
                                    `write.aborted`, with no values. PostgreSQL stopped it for a deadlock, for a
                                    wait for a lock past `lock_timeout`, for a failed serialization, or for a rule
                                    of the database, such as a unique key. The same request can succeed when it is
                                    sent again later, or gets the error of what is wrong, such as
                                    `external_id.taken`.
                                    """,
                            content = @Content(mediaType = "application/json",
                                    schema = @Schema(implementation = ErrorRepresentation.class))),
                    @APIResponse(name = "ContentTooLarge",
                            description = """
                                    The body has more than 10 MiB. The error is `request.too_large`, with the
                                    largest number of bytes in `max`. When the limit of Keycloak itself refuses the
                                    body, the response is empty.
                                    """,
                            content = @Content(mediaType = "application/json",
                                    schema = @Schema(implementation = ErrorRepresentation.class))),
                    @APIResponse(name = "ServiceUnavailable",
                            description = """
                                    PostgreSQL stopped a statement of the request because it ran past
                                    `statement_timeout`, also while it waited for a lock, or because an
                                    administrator stopped it. The error is `request.timed_out`, with no values.
                                    The same request can succeed when it is sent again later. A heavy request fails
                                    again until the limit of the database changes. The response has no
                                    `Retry-After`.
                                    """,
                            content = @Content(mediaType = "application/json",
                                    schema = @Schema(implementation = ErrorRepresentation.class))),
                    @APIResponse(name = "ImportFailed",
                            description = """
                                    A row failed, and the body is the report with every bad row.
                                    Or the request itself is bad, and the body is an error.
                                    """,
                            content = @Content(mediaType = "application/json",
                                    schema = @Schema(oneOf = {ImportReportRepresentation.class,
                                        ErrorRepresentation.class})))
                },
                parameters = {
                    @Parameter(name = "after", in = ParameterIn.QUERY,
                            description = "The cursor from the `Link` header of the page before.",
                            schema = @Schema(type = SchemaType.STRING)),
                    @Parameter(name = "asOf", in = ParameterIn.QUERY,
                            description = "The date to read. The default is today in the time zone of the realm.",
                            schema = @Schema(type = SchemaType.STRING, format = "date")),
                    @Parameter(name = "changeOrder", in = ParameterIn.QUERY,
                            description = """
                                    The ID of the change order that the write belongs to.
                                    A request that names an unknown change order gets 400 and writes nothing.
                                    """,
                            schema = @Schema(type = SchemaType.STRING, format = "uuid")),
                    @Parameter(name = "employerId", in = ParameterIn.QUERY,
                            description = "The ID of the org unit that employs, to keep.",
                            schema = @Schema(type = SchemaType.STRING, format = "uuid")),
                    @Parameter(name = "externalEmployer", in = ParameterIn.QUERY,
                            description = "The code of the external employer that employs, to keep. An item that is "
                                    + "no longer active can be named too.",
                            schema = @Schema(type = SchemaType.STRING)),
                    @Parameter(name = "first", in = ParameterIn.QUERY,
                            description = "The number of entries to skip.",
                            schema = @Schema(type = SchemaType.INTEGER, format = "int32", minimum = "0", defaultValue = "0")),
                    @Parameter(name = "hierarchy", in = ParameterIn.QUERY,
                            description = "The code of the hierarchy. The default is the hierarchy `default`.",
                            schema = @Schema(type = SchemaType.STRING)),
                    @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                            description = "The ID of the resource.",
                            schema = @Schema(type = SchemaType.STRING, format = "uuid")),
                    @Parameter(name = "jobTitle", in = ParameterIn.QUERY,
                            description = "The code of a job title to keep.",
                            schema = @Schema(type = SchemaType.STRING)),
                    @Parameter(name = "max", in = ParameterIn.QUERY,
                            description = "The largest number of entries to return.",
                            schema = @Schema(type = SchemaType.INTEGER, format = "int32", minimum = "0", maximum = "1000",
                                    defaultValue = "100")),
                    @Parameter(name = "occupation", in = ParameterIn.QUERY,
                            description = "The code of an occupation to keep.",
                            schema = @Schema(type = SchemaType.STRING)),
                    @Parameter(name = "role", in = ParameterIn.QUERY,
                            description = "The code of a role to keep.",
                            schema = @Schema(type = SchemaType.STRING)),
                    @Parameter(name = "unitCategory", in = ParameterIn.QUERY,
                            description = "The categories of units to keep, with a comma between them. The default "
                                    + "is every category. A unit is in one category on a date, by its unit type. "
                                    + "`ORDINARY_UNIT` is a unit of none of the others, such as a department. "
                                    + "`LEGAL_ENTITY` is a legal entity, such as a company. `LATERAL_UNIT` is a "
                                    + "lateral unit, such as a committee. `ROLLUP_UNIT` is a rollup unit, such as a "
                                    + "region.",
                            style = ParameterStyle.FORM, explode = Explode.FALSE,
                            schema = @Schema(type = SchemaType.ARRAY, implementation = UnitCategory.class,
                                    minItems = 1, uniqueItems = true)),
                    @Parameter(name = "userId", in = ParameterIn.PATH, required = true,
                            description = "The ID of the Keycloak user.",
                            schema = @Schema(type = SchemaType.STRING))
                }))
package net.exoego.keycloak.fuhito.rest;

import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.ReportingLine;
import net.exoego.keycloak.fuhito.domain.UnitCategory;
import org.eclipse.microprofile.openapi.annotations.Components;
import org.eclipse.microprofile.openapi.annotations.ExternalDocumentation;
import org.eclipse.microprofile.openapi.annotations.OpenAPIDefinition;
import org.eclipse.microprofile.openapi.annotations.enums.Explode;
import org.eclipse.microprofile.openapi.annotations.enums.ParameterIn;
import org.eclipse.microprofile.openapi.annotations.enums.ParameterStyle;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.info.Info;
import org.eclipse.microprofile.openapi.annotations.info.License;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.servers.Server;
import org.eclipse.microprofile.openapi.annotations.servers.ServerVariable;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
