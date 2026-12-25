# Import

This document explains how to load data in bulk.
All paths are below `/admin/realms/{realm}/fuhito`.

## The idea

An import describes the state from an effective date.

- A new thing starts on that date.
- A change to an existing thing takes effect on that date.
- A row that matches what is stored does nothing. So the same file can be sent twice.

All rows are written, or none.
A dry run does every check and writes nothing.
Every bad row is reported, not only the first one.

## How rows are matched

| List | Matched by |
|---|---|
| Kinds of reference data | ID in the system of the source, or ID |
| Attribute definitions | ID in the system of the source, or ID |
| Hierarchies | ID in the system of the source, or ID |
| Reference items | ID in the system of the source, or ID |
| Org units | ID in the system of the source, or ID |
| Parents in hierarchies | Hierarchy and org unit |
| People | ID in the system of the source, or ID |
| Periods of service | ID in the system of the source, or ID |
| Assignments | ID in the system of the source, or ID |
| Reporting lines | ID in the system of the source, or ID |
| Roles over org units | ID in the system of the source, or ID |
| Qualifications | ID in the system of the source, or ID |
| IDs of other systems | Type of resource, resource, and source |
| Change orders | ID in the system of the source, or ID |

The source is the name of the system or the sheet that the rows come from.
It keeps the external IDs of two systems apart. The default is `import`.
A row matches a stored thing that has the external ID of the row in the system of the source, whichever system made the thing. So a file of the payroll system finds a person that the HR system made, once the person has an ID of the payroll system. `PUT /external-ids` and the list of IDs of other systems give those IDs.
A row that matches nothing makes a new thing. Its external ID is stored as the ID of the system of the row. A new org unit, person, period of service, assignment, or qualification also keeps that system as its `source`. The other things keep no system.
References such as `parentExternalId` and `personExternalId` are matched the same way, with the source of the row.
A row can name a stored thing by `id` in place of the external ID, also when the thing has no external ID. An external ID beside it must be one of that thing in the system of the source, or the row fails with `import.id_mismatch`. An `id` that names nothing fails with `import.id_unknown`. A row with neither fails with `invalid.required`, also when it gives `source`. A CSV export has `id` in every row. A new thing has no ID.

A row never finds a stored thing by its values, such as a code or the manager of a line. A system that has no ID for a thing derives one by its own rule before it sends the file, for example from the kind and the code of a reference item. Codes and numbers stay values that no other thing has, so a new row with a taken code fails.

Some values tell what a thing is, so they never change. A row of a stored thing that leaves one out keeps it. Another value fails with `import.value_fixed`. Null fails with `invalid.required`, or takes the default of a value that has one, such as the kind of a reporting line. A different thing needs a different external ID. These values are the following.

- The code of a kind of reference data.
- The target and the name of an attribute definition.
- The code of a hierarchy.
- The kind and the code of a reference item.
- The assignment, the manager, and the kind of a reporting line.
- The period of service, the org unit, the role, and `includesDescendants` of a role over an org unit.
- The start of an org unit, a period of service, an assignment, a reporting line, and a role over an org unit, in `validFrom`.

Parents in hierarchies and the IDs of other systems have no ID of their own, so they keep their keys. How a row names another thing does not change either. For example, an assignment names its job title by code and its period of service by `periodOfServiceExternalId`.

### The source of a row

A row can give its own `source`. A row that leaves it out takes the source of the document, which is `import` by default. `null` takes it too, as for other values with a default. In a CSV file, an empty cell and `#CLEAR` take the `source` of the query.

The source of a row is the system of the external IDs that the row gives. A row that gives none of them finds nothing by its own `source`. So a row by `id` with its own `source` and no external ID can only give the `source` that the thing keeps. Another `source` fails with `import.value_fixed`, which names the field `source` and the `id` of the thing. A thing that keeps no source takes no `source` in such a row. The `PUT` of a resource follows the same rule with `invalid.value_fixed`. A failed row fails the whole import, so it writes nothing.

| List | `source` of a row is the system of | A row by `id` with `source` and none of them |
|---|---|---|
| `refKinds`, `attributeDefinitions`, `refItems`, `hierarchies`, `changeOrders` | `externalId` | Fails. These things keep no source |
| `unitRoles` | `externalId`, `periodOfServiceExternalId`, and `orgUnitExternalId` | Fails. A role keeps no source |
| `reportingLines` | `externalId`, `assignmentExternalId`, and `managerPersonExternalId` | Fails. A line keeps no source |
| `orgUnits` | `externalId`, `parentExternalId`, and `successorExternalIds` | Fails unless it is the `source` of the unit |
| `people` | `externalId` | Fails unless it is the `source` of the person |
| `periodsOfService` | `externalId`, `personExternalId`, `employerExternalId`, and `continuesPeriodOfServiceExternalId` | Fails unless it is the `source` of the period of service |
| `assignments` | `externalId`, `periodOfServiceExternalId`, and `orgUnitExternalId` | Fails unless it is the `source` of the assignment |
| `qualifications` | `externalId` and `personExternalId` | Fails unless it is the `source` of the qualification |
| `orgUnitParents` | `orgUnitExternalId` and `parentExternalId` | A row has no `id`. A row with `source` and neither of them fails, because a parent keeps no source |
| `externalIds` | `externalId`. `source` is part of the key of the row | A row has no `id`. Every row uses `source` |

A CSV file of each list follows the same rule. A row of a CSV export has `source` and `externalId` together, only the `source` that the thing keeps, or neither. So an exported file loads again.

The client of the caller must be allowed to write for the source of each row that uses it.

| Row | Uses its source |
|---|---|
| A row with no `id` | Yes. It finds its thing by `externalId`, or makes a new one |
| A row that names another thing by an external ID, such as `parentExternalId` or `personExternalId` | Yes |
| A row of `externalIds` that gives another ID, or that removes one | Yes |
| A row with `id` and no external ID, or only the `externalId` that the thing has | No |
| A row of `externalIds` with the ID that the resource has | No |
| A row of an exported CSV file | No. It has `id`, and it names every other thing by its ID |

One row for a source that the client may not write for fails the whole import with 403 and `source.not_allowed`. The error is not in the report, and nothing is written. A dry run fails the same way.
A document that names no `source` has `import`, so its client needs `import`. [The systems that a client may write for](keycloak-integration.md#the-systems-that-a-client-may-write-for) says how a realm lists them.

A client writes only for the org units that the realm names for it. Each row outside them is an error in the report with `org_unit.not_allowed`, and nothing is written. A row that changes nothing passes. [The org units that a client may read and write](keycloak-integration.md#the-org-units-that-a-client-may-read-and-write) says what each row needs.

## People

The list `people` loads people, also those with no Keycloak user, such as staff who left long ago or never log in. It comes before the periods of service.

- A row has `primaryLanguage`, `names`, and the attributes, as `POST /people` has them. It can link a user with `username` or `userId`. A row with both fails with `import.user_twice`. A row that leaves out both keeps the link that is stored, and null for them removes it. A row that links a user can leave out the names.
- A row never finds a person by its user. A row with an external ID that names nothing makes a new person. If its user has a person already, the row fails with `import.user_taken`, and the error names that person by `personId`. A row of that person names it by `id` or by an external ID that it has. The list `externalIds` gives it the ID of another system.
- A row of a stored person that names another user links the person to that user, as `PUT /people/{id}` does. A user who has another person fails with `person.user_taken`.
- A row can have `validFrom`, the first date of its names. A new person without it has names that hold for every date. A stored person without it gets the names of the row from the effective date, and keeps its old names for the dates before. Null is the same as no `validFrom`, as it names a date and no stored value. A row compares with the names of its date, so the same row changes nothing the second time. Two rows of one person with two dates load two periods of names, for example the names before and after a marriage from a system that kept them. A row with `validFrom` and no names after the merge fails with `person.valid_from_needs_names`.
- A row of a period of service can name its person by `personExternalId`, with the same source. A person with no user is named this way. With a user as well, the user must be the one of that person, or the row fails with `import.user_mismatch`. `POST /periods-of-service` follows the same rule for `personId` and `userId`.
- A row for a stored period of service may leave out the person and the user. The period of service keeps its person. Null for them fails with `invalid.required`.
- A row with an external ID that a mask or an erase removed from a person fails with `external_id.removed`, and so does a row of `externalIds` that gives a person such an ID. Without this, the file would make a new person for the one that was cleared. Leave the person out of the file. For a person who comes back, allow the ID again with `DELETE /removed-ids` first. See [personal-data.md](personal-data.md).
- A row that names a user whose person was erased fails with `person.user_erased`, in every list where the row would make a person for the user or link one to it. Leave the user out of the file. For a person who comes back, allow the user again with `DELETE /removed-ids?userId=` first. See [personal-data.md](personal-data.md).
- A row that gives a masked person a value that a mask clears fails with `person.masked`. So does a row that gives such a value to a record of the person, in any list. The values are the names, the staff number, the leave reason, the end reason, the number of a qualification, the attributes, and the IDs of other systems. Leave the person out of the file, or take the mask away first. See [personal-data.md](personal-data.md).

## JSON

`POST /imports` takes one document with several lists.
The lists are applied in the order kinds of reference data, attribute definitions, reference items, hierarchies, org units, parents in hierarchies, change orders, people, qualifications, periods of service, roles over org units, assignments, reporting lines, IDs of other systems.

```json
{
  "effectiveDate": "2026-04-01",
  "dryRun": false,
  "source": "sheet",
  "refItems": [
    {"externalId": "OCCUPATION.nurse", "kind": "OCCUPATION", "code": "nurse", "primaryLanguage": "en",
     "names": {"en": {"name": "Nurse"}}}
  ],
  "orgUnits": [
    {"externalId": "H", "primaryLanguage": "en", "names": {"en": {"name": "X Hospital"}},
     "validFrom": "1998-04-01"},
    {"externalId": "W1", "primaryLanguage": "en", "names": {"en": {"name": "Ward 1"}}, "parentExternalId": "H"}
  ],
  "periodsOfService": [
    {"externalId": "E1", "username": "nurse", "staffNumber": "N-001"}
  ],
  "assignments": [
    {"externalId": "A1", "periodOfServiceExternalId": "E1", "orgUnitExternalId": "W1",
     "occupation": "nurse", "primary": true}
  ]
}
```

### A key that a row leaves out

| In a row | Meaning |
|---|---|
| The key is missing | Keep the stored value |
| `null` | Clear the stored value |
| `""` or a text of only spaces | Fails, for every field |
| An empty array `[]` | Fails. Use `null` to clear a list |

- An object such as `attributes` or `names` merges by key. A missing key keeps the stored value, and a key with `null` clears it. For example, `"names": {"en": null}` removes the names in English, as `name:en` with `#CLEAR` does in CSV. A name in `attributes` needs a definition, also with null, as in a REST write. So `"attributes": {"typo": null}` fails the row with `attribute.unknown` when `typo` has no definition. The names of one language merge by field too, so `"names": {"ja": {"shortName": null}}` removes the short name and keeps the name.
- A key of `names` and `primaryLanguage` are tags in the form that `java.util.Locale.toLanguageTag()` gives back, as in a REST write. So a key such as `JA` or `en-us` fails the row with `invalid.language_tag`, also with `null`, such as `{"JA": null}`.
- `primaryLanguage` must be a key of the names after the merge, as in a REST write.
- `null` for a value that a thing must have, such as a name of the primary language or the start of a stored thing, fails with `invalid.required`, as a missing value of a new thing does. A value with a default, such as `status`, `active`, `head`, or `displayOrder`, takes the default.
- A new thing has nothing stored, so a missing key and `null` both mean no value, and required values must be there.
- An empty text, a text of only spaces, and an empty array fail with `invalid.blank`, which names the field, for example `names.en.shortName` or `attributes.beds`. This holds for every field, also for a text in the attributes. A REST write rejects an empty text and an empty array with the same error.
- A text with NUL (U+0000) or with half of a surrogate pair, such as `"\ud800"`, fails with `invalid.character`. The database cannot store such a text as it is sent. The error names the field and the `codePoint`, for example `U+0000`. This holds for every field, also for a code, a staff number, and a text or a key in the attributes. A REST write rejects such a text with the same error. Other characters, such as emoji and combining marks, are stored as sent, apart from the hidden characters below.
- A name or a key with a hidden character fails with `invalid.hidden_character`, which names the field and the `codePoint`, for example `U+200B`. Hidden characters are the control characters, such as a tab, every line break, and the format characters of Unicode (the category Cf), such as a zero-width space or U+202E, which turns the direction of the text. This holds for the names (`name`, `shortName`, `phoneticName`) of org units, people, reference items, and kinds of reference data, the `name` of a hierarchy, the `title` of a change order, the `number` of a qualification, the `name` of an attribute definition, `externalId`, and the IDs of other things, such as `parentExternalId`. So a name with a line break from a cell of a spreadsheet fails. The joiners U+200C and U+200D are the one exception. Names in Persian and in scripts of India need them, so every field of this list takes them but an external ID and the `name` of an attribute definition. A `note`, an `externalReference`, and the values of attributes keep hidden characters. A REST write follows the same rule.
- An external ID that is not in the Unicode form NFC fails with `invalid.not_nfc`, which names the field. The kana `ブ` can be one character (NFC) or `フ` with a mark (NFD), and both look the same. An ID finds only the same text, so a file in the other form would make a second person. The import changes no ID, so send it in NFC. NFC replaces some old forms of kanji, for example `神` (U+FA19) by `神` (U+795E). So an ID with such an old form fails. A name is not checked for NFC, and keeps the form that it is sent in. A REST write follows the same rule.
- A text that starts or ends with white space fails with `invalid.surrounding_space`, which names the field, for example `names.ja.name`. White space is what `String.strip()` of Java removes, so a tab, a line break, and the full-width space count. So `" Sales "`, `"山田太郎　"`, and `"line 1\nline 2\n"` fail. The import stores a text as it is sent and strips nothing. This holds for the names (`name`, `shortName`, `phoneticName`) of org units, people, reference items, and kinds of reference data, the `name` of a hierarchy, the `title` and the `externalReference` of a change order, the `number` of a qualification, `timeZone` and `dayStart`, `externalId`, and the values of attributes of the type `STRING`. A REST write rejects such a text with the same error.
- A key by which a row names a stored thing fails in the same way before the import looks it up. Such keys are the `externalId` of the row and the IDs of other things, such as `parentExternalId`, `personExternalId`, and each item of `successorExternalIds`. So a row with `id` and the `externalId` `"H "` fails with `invalid.surrounding_space`, which names `externalId`, and not with `import.id_mismatch`. The same holds for `invalid.hidden_character` and `invalid.not_nfc`. A `source` that is no code fails with `invalid.code` before the lookup too. `GET /external-ids/lookup` only reads, so it checks no form. An ID with spaces around it finds nothing there and fails with 404 and `external_id.unknown`.
- A text longer than its field fails, as in a REST write. The length counts characters, so an emoji is one character. A text with no other rule, such as the `externalReference` of a change order, fails with `invalid.too_long`, which names the field and the `max`. The `note` of a change order has at most 4000 characters.
- A CSV file follows the same rule. An empty cell is a missing key, and `#CLEAR` is `null`. A cell is read as it is, so a cell of only spaces fails with `invalid.blank` and the cell `Sales ` fails with `invalid.surrounding_space`, as in a JSON row. A cell with NUL fails with `invalid.character`, which names the column.
- An object gives each key once. A document that gives one key twice in one object fails with 400 and `invalid.duplicate_key` before any row is read. The error is not in the report of the rows. It names the key with its path, such as `orgUnits[1].names.ja` for the second row of `orgUnits`, or `effectiveDate`. No value is dropped. This holds for every object, also `attributes` and `names`, and for every REST write. A CSV file with a column twice fails with `csv.bad_column`.
- A key that the document does not have fails with 400 and `invalid.unknown_key` before any row is read, and nothing is written. Every REST write, a restore, and the steps of a reorganization give the same error. The error is not in the report of the rows. It names the key with its path, such as `periodsOfService[2].employerExternalID` for a typo in the third row of `periodsOfService`, `orgunits` for a list with a typo in its name, `dryrun`, or `orgUnits[0].names.ja.shortname`. This holds for the keys of the document, of each row, and of the names of one language. A key of another list fails too, such as `orgUnitId` in a row of `people`. The keys of `attributes` are the names of attributes, and a name with no definition fails the row with `attribute.unknown`. A CSV file with a column that its list does not have fails with `csv.bad_column` in the same way.
- A value of another JSON type than its field fails with 400 and `invalid.type` before any row is read, and nothing is written. Every REST write, a restore, and the steps of a reorganization give the same error. The error is not in the report of the rows. It names the field with its path in `field`, such as `refItems[0].displayOrder`, and the type of the field in `type`, which is `string`, `integer`, `number`, `boolean`, `object`, or `array`. No value is converted. So `"3"`, `3.7`, and `3.0` fail for `displayOrder`, `"false"` fails for `active`, `123` fails for `code`, and `"50"` fails for `allocationPercent`. A number such as `workPercent` takes `50`, `50.0`, and `5E1`, which are the same number. `"dryRun": null` fails too, because a document that leaves out `dryRun` gets false. A row that is not an object fails with the path of the row, such as `orgUnits[0]`. The values of `attributes` keep their JSON type, and their definitions check them. So `"3"` for an attribute of the type `NUMBER` fails the row with `attribute.bad_value`.
- An ID that the extension makes, such as `id`, `parentId`, `personId`, or an item of `successorIds`, is the text of a UUID in lower case. An ID in another form fails with 400 and `invalid.id` before any row is read, and nothing is written, as in a REST write. The error is not in the report of the rows. It names the field with its path, such as `orgUnits[0].parentId`, and the text in `value`. In a CSV file, such a cell fails its row with `invalid.id`, which names the column. The ID of a Keycloak user, such as `userId`, can have another form.
- A whole number outside the range of its field fails with 400 and `invalid.out_of_range` before any row is read, and nothing is written. Every REST write, a restore, and the steps of a reorganization give the same error. The error is not in the report of the rows. It names the field with its path in `field`, such as `refItems[0].displayOrder`, and the limits in `min` and `max`. `displayOrder` takes a number from -2147483648 to 2147483647. A number with more than 1000 characters fails with 400 and `invalid.too_long`, which names the field with its path and the `max`, whatever the field. A CSV file reads a cell of `displayOrder` that is too large as no number, and fails the row with `csv.bad_number`.
- A decimal number of a row is read as it is written, as in a REST write. It is not rounded to a 64-bit floating point number first. So `"workPercent": 50.000000000000001` fails the row with `invalid.percent`, and is not stored as 50. `1e400` fails with `invalid.percent` too. A value of the type `NUMBER` in `attributes` must be a number that a 64-bit floating point number gives back as the same number, as [the concepts](concepts.md#free-attributes) say. So `1e400`, `1e-400`, `50.000000000000001`, and `9007199254740993` fail the row with `attribute.bad_value`. A number whose exponent is too large or too small to read, such as `1e9999999999`, fails with 400 and `invalid.number` before any row is read, and nothing is written. It names the field with its path, such as `orgUnits[0].attributes.beds`, and the number in `value`. A CSV cell of an attribute of the type `NUMBER` follows the same rule, and a cell that does not fit fails the row with `csv.bad_number`, which names the column, such as `attributes.beds`. So does a cell such as `1e999999999`, which the import rejects before it makes the digits of the number.

### Rules for lists

- A row of a reference item has `primaryLanguage` and `names`, as `POST /ref-items` has them. It can have `validFrom`, the first date of its names. A new item without it has names that hold for every date. A stored item without it gets the names of the row from the effective date, and keeps its old names for the dates before. Null is the same as no `validFrom`, as it names a date and no stored value. A row compares with the names of its date, so the same row changes nothing the second time. Two rows of one item with two dates load two periods of names, for example the names of a job title from a system that kept them.
- The list `refKinds` adds kinds of reference data to the realm. A row has `code`, `primaryLanguage`, and `names`, as `POST /ref-kinds` has them. A row of a stored kind changes its names and keeps its code. A fixed kind such as `UNIT_TYPE` is in every realm and cannot be a row.
- The list `attributeDefinitions` defines free attributes. A row has `target`, `name`, `type`, `refKind`, `multiple`, `required`, and `fillValue`. A row of a stored definition changes `required`, as `PUT /attribute-definitions/{id}` does. The target, the name, the type, the kind, and `multiple` stay, and another value fails the row with `import.value_fixed`. A row that makes a definition required needs `fillValue` when a row of the resource has no value, as the `PUT` does, and puts it into each such row. The resource of each such row counts up its version once in the import, also when a later row of the same import writes it. It gets an entry in the change log for the fill. The definitions come before the reference items, so that a row of a reference item can set an attribute that the same document defines.
- The list `hierarchies` adds hierarchies. A row has `code` and `name`. A row of a stored hierarchy changes its name and keeps its code. A row names the default hierarchy by its `id`, which the CSV export has, or by an ID that the list of IDs of other systems gave it. The code `default` in a row of a new hierarchy fails, as the code is taken.
- Rows of org units can come in any order. A parent is applied before its children.
- A parent with no external ID of the same source can be named by `parentId`, the ID of the unit. A row gives `parentExternalId` or `parentId`, not both.
- A row of an org unit gives its parent in the default hierarchy. It can have `hierarchy`, as a read of an org unit has it, but only as `default`. This holds for a new unit and for a stored one. Another value fails the row with `invalid.value_fixed`, which names `hierarchy`. A code that no hierarchy has fails the same way. The list `orgUnitParents` below gives a parent in another hierarchy. A CSV file has no column `hierarchy`.
- The list `orgUnitParents` gives the parent of an org unit in a hierarchy from the effective date. A row has `hierarchy`, the unit by `orgUnitExternalId` or `orgUnitId`, and the parent by `parentExternalId` or `parentId`. A row with null for the parent takes the unit out of the hierarchy, and a row that leaves out the parent keeps it. The parent in the default hierarchy is in the row of the org unit, but a row of this list can name the default hierarchy too.
- A row of a stored org unit can name it by `id`, also when the unit has no external ID. An external ID beside it must be the one of that unit.
- A row of a stored period of service or assignment can name it by `id` the same way.
- A row of a period of service can name its person by `personId` and its employer by `employerId`. A row gives the external ID or the ID, not both.
- A row of an assignment can name its period of service by `periodOfServiceId` and its org unit by `orgUnitId` the same way. A row of a stored assignment that leaves out both keeps the stored ones.
- The list `reportingLines` gives the manager of an assignment. A row names the line by `externalId` or `id`, the assignment by `assignmentExternalId` or `assignmentId`, and the manager by `managerPersonExternalId`, `managerPersonId`, or `managerUsername`. `kind` is `SOLID` or `DOTTED`, and the default is `SOLID`. The assignment, the manager, the kind, and the start of a stored line do not change. A new solid line fails with `reporting_line.solid_exists` while the assignment has a solid line on the same dates, as `POST /reporting-lines` does. The error names that line. So a change of the manager is two rows. One row ends the stored line with `validTo`, and one row adds the new line with another external ID. The two rows can come in any order. With no `validTo`, a line lasts as long as the assignment.
- The list `unitRoles` gives the roles that periods of service hold over org units. A row names the role by `externalId` or `id`, the period of service by `periodOfServiceExternalId` or `periodOfServiceId`, the unit by `orgUnitExternalId` or `orgUnitId`, and the role by the code of a reference item of the kind `UNIT_ROLE`. The period of service, the unit, the role, `includesDescendants`, and the start of a stored role do not change. A new role fails with `unit_role.overlap` while the period of service holds the same role over the unit on the same dates, as `POST /unit-roles` does. The error names that role. So a change of `includesDescendants` is two rows. One row ends the stored role with `validTo`, and one row adds the new role with another external ID. The two rows can come in any order. With no `validTo`, a role lasts as long as the period of service.
- The list `qualifications` gives qualifications such as licenses. A row names the person by `personExternalId`, `personId`, or `username`. A row of a stored qualification may leave out the person. A row of a stored qualification changes the kind, the number, the dates, and the attributes that it gives. Null for `validTo` removes the end. A row of a stored qualification with no `validFrom` keeps the stored start, as an empty cell of a CSV file does. A new qualification with no `validFrom` starts on the effective date.
- The list `externalIds` gives the IDs that systems have for resources, as `PUT /external-ids` does. A row has `resourceType`, `resourceId`, `source`, and `externalId`. `resourceType` is any type that `PUT /external-ids` takes. Another external ID replaces the stored one, and null removes it. A row that leaves out `externalId` keeps the stored one. A resource keeps its `source` when the ID of that system is removed.
- The list `changeOrders` gives change orders. A row has the values of `POST /change-orders`. It can name the approver and the requester by `approverUsername` and `requesterUsername` too. It can name the org unit by `orgUnitExternalId` too, also a unit of the same document. A row of a stored order changes the values that it gives, the number too. A new order with a taken number fails with `change_order.number_taken`. A row of a new order with no `effectiveDate` takes the effective date of the import. A row of a stored order with no `effectiveDate` keeps the stored date, as an empty cell of a CSV file does. Null gives the effective date of the import. The announcement is a fact of its own, so it is not part of a row. Record it with `POST /change-orders/{id}/announce`. A row that changes the effective date, the approver, or the requester of an order that is in use fails with `change_order.value_fixed`. See "What a change order says" in [history.md](history.md).
- A new row can have its own `validFrom`. A row of a stored org unit, period of service, assignment, reporting line, or role over an org unit can leave it out. Otherwise it must be the stored start, or the row fails with `import.value_fixed`. Null fails with `invalid.required`. The stored start is the first date of the whole thing. For an org unit it is the first date of its first details. For a period of service it is not the start of the terms of the date, and for an assignment it is not the start of the details of the date. The CSV exports of periods of service, assignments, reporting lines, and roles over org units have the stored start in `validFrom`. The file of org units has no `validFrom`. So an exported file loads again.
- A row with `validTo` ends the thing on that date. A period of service can also carry `endReason`. Null removes the end of a stored org unit, period of service, assignment, reporting line, or role over an org unit, as `DELETE /org-units/{id}/end` and the others do. An assignment and a role over an org unit then end with their period of service, and a reporting line with its assignment. A later end and null keep the rules of `PUT .../end` and `DELETE .../end`.
- Only a period of service with an end has an end reason. A row that gives `endReason` and leaves the period of service with no end fails with `period_of_service.end_reason_without_end`, which names the `endReason`. This holds for a new period of service with no `validTo`, for null in `validTo`, and for a stored period of service with no end. A CSV row fails the same way, with `#CLEAR` in `validTo` or with an empty cell there and no stored end. Null in `validTo` with no `endReason` removes the stored end reason with the end, as `DELETE /periods-of-service/{id}/end` does.
- A row of an org unit can link the unit to a Keycloak organization by `organizationAlias`. A row that leaves it out keeps the link, and null removes it. As `PUT /org-units/{id}/organization` does, the import asks for the permission to manage the old and the new organization. An unknown alias fails with `import.organization_unknown`.
- A row of an org unit can set `timeZone` and `dayStart`, as `PUT /org-units/{id}/time-settings` does. A row that leaves one out keeps it, and null removes it.
- A row of an org unit or of an assignment can carry `workLocation` and `costCenter`, the codes of items of the kinds `WORK_LOCATION` and `COST_CENTER`. They are details like the others, so a row that leaves one out keeps it, and null clears it. The record then takes the one of the unit or of a unit above it. An unknown code fails with `ref_item.unknown`.
- A row of an org unit with `validTo` can name the units that follow it from that date, by `successorExternalIds` with the same source or by `successorIds`. The end and the successors are one write, as in the step `succeed` of a reorganization. One successor is a succession, and several are a split. A successor can come later in the same document. A unit that ended on the same date with the same successors stays as it is. Other successors fail with `import.successors_differ`, because a succession does not change.
- The same document can be sent again, for example after a timeout. A thing that ended by the effective date only compares its end. A thing that starts after the effective date must match what is stored on its first date, or the row fails with `not_valid_on`.
- A new period of service names its employer by `employerExternalId`. It is the external ID of an org unit that is a legal entity. A row can leave it out when the realm has exactly one legal entity.
- A row of a period of service can name an external employer, such as a staffing agency, by `externalEmployer`. It is the code of a reference item of the kind `EXTERNAL_EMPLOYER`. The CSV header is `外部の雇用主`. A row gives the employer or the external employer, not both, or it fails with `period_of_service.employer_twice`. A new period of service needs an active item. An unknown code fails with `period_of_service.external_employer_unknown`, and an inactive item with `period_of_service.external_employer_inactive`. The list `refItems` comes before the periods of service, so one document can add the agency and the people it employs.
- The employer of a stored period of service never changes. A row that names another employer or another external employer is rejected with `import.employer_mismatch`. A row of a stored period of service may name an external employer that is no longer active.
- After a transfer between employers, a row of the new period of service can name the one it continues by `continuesPeriodOfServiceExternalId` or `continuesPeriodOfServiceId`. It must be of the same person. The link is set when the row makes the new period of service. A stored one with another link fails with `import.continues_mismatch`.
- The period of service that a new one continues must end on the start of the new one or before. A gap between the two is fine. Otherwise the row of the new one fails with `period_of_service.continues_holds`, and the error names the one it continues. So a file of a transfer ends the old period of service with `validTo` on the start of the new one. The row that ends it and the row of the new one can come in any order. A row that sets the end of a period of service that another one continues fails the same way when the end comes after the start of the other one. So a later file cannot open the old one again.
- A person has at most one period of service at one employer on a date. A new row, a later end, or a removed end that would break this fails with `period_of_service.overlap`, and the error names the other period of service. The check looks at what the whole list made, so the row that ends the old one and the row of the next one can come in any order. A period of service that continues another is checked by the rule above instead.
- An assignment names no assignment that it continues. A read of the new assignment lists the old one in `endedOnStart` when the old one ends on its start with the same primary flag. An assignment ends on its own end or on the end of its period of service.
- A row that changes `endedOnStart` of another assignment gives that one a new version and a propagated change, as the same write of the API does. The entry names the row that did it. An assignment that the import writes gets none.
- A row of a unit type can carry `unitCategory`, which is `ORDINARY_UNIT`, `LEGAL_ENTITY`, `LATERAL_UNIT`, or `ROLLUP_UNIT`. The CSV header is `組織分類`. A new unit type without it has ordinary units. A row that leaves it out keeps the category of a stored item.
- A row of an assignment kind can carry `actingHead`. The CSV header is `代行`. A row that leaves it out keeps the mark of a stored item.
- A row of an org unit follows the rules of rollup units in "Rollup units" of the concepts. A row cannot give a rollup unit a parent, or put a unit below one. A row that gives a stored unit a rollup type and no parent takes the parent away first, then changes the details. The children of the unit must move away in earlier rows or documents.
- The user of a period of service is named by `username` or by `userId`. A row with both fails with `import.user_twice`. The user must exist.
- The period of service belongs to the person of that user. The import creates the person when the user has none.

## CSV

`POST /imports/csv/{list}` takes one file. The list is `ref-kinds`, `attribute-definitions`, `ref-items`, `hierarchies`, `org-units`, `org-unit-parents`, `people`, `periods-of-service`, `assignments`, `reporting-lines`, `unit-roles`, `qualifications`, `external-ids`, or `change-orders`.

`GET /imports/csv/org-units?asOf=` gives the org units of a date as such a file, for a change in a spreadsheet. Each row has the column `id`, so a unit with no external ID loads again too. The columns `source` and `externalId` hold the system that made the unit and the ID that the unit has there, as the other files of records do. The IDs of other systems are in the file of `external-ids`. The parent is in the column `parentId`. A unit that ends has `validTo`, and its successors are in `successorIds`. A linked unit has the alias of its Keycloak organization in `organizationAlias`. In a file, `#CLEAR` there removes the link. The file has `timeZone` and `dayStart` too, and `#CLEAR` removes one. With `header=ja`, the names of the columns are in Japanese. The file is UTF-8 with a byte order mark, which spreadsheets need to read it as UTF-8. The same file loaded on the same date changes nothing. The file has the columns of every language other than the primary one that a unit of the date has a name in. When another write gives a unit a name in a new language while the file is written, the export fails with 409 and `csv.export_changed`, so that no name is left out. Export it again.

`GET /imports/csv/ref-kinds` gives the kinds that the realm added the same way. `GET /imports/csv/attribute-definitions` gives the definitions of attributes the same way. `GET /imports/csv/hierarchies` gives the hierarchies the same way, the default one too.
Kinds, definitions, hierarchies, reference items, reporting lines, roles over org units, and change orders keep no system that made them. So the columns `source` and `externalId` of their files hold the first of their IDs, by the name of the system. The row loads again by its `id` all the same.

`GET /imports/csv/ref-items?asOf=` gives the reference items of every kind the same way, the inactive ones too, with the names of the date. Each row has `id`, `source`, and `externalId`. `unitCategory` and `actingHead` are empty for a kind that cannot have them. The file has no `validFrom`, so a name changed in it loads as names from the effective date. A file to load can have the column `validFrom`, and empty cells of a row then keep the stored values of that date.

`GET /imports/csv/org-unit-parents?asOf=` gives the parents of the date in every hierarchy but the default one. It names the units by `orgUnitId` and `parentId`. In a file, empty cells of the parent keep the stored parent, and `#CLEAR` takes the unit out of the hierarchy.

`GET /imports/csv/people` gives the people the same way, with the names of today. The file leaves out the link to a Keycloak user: an empty cell keeps the stored link, and the ID of a user who was removed from Keycloak would not load again. The file has no `validFrom`, so a name changed in it loads as names from the effective date. A file to load can have the column `validFrom`, and empty cells of a row then keep the stored values of that date.

`GET /imports/csv/periods-of-service?asOf=` gives the periods of service that hold on the date, with the terms of that date. Each row has `id`, and `continuesPeriodOfServiceId` for a period of service that continues another. It names the person by `personId` and the employer by `employerId`, because many have no external ID of the source of the row. A period of service with an external employer names it by its code in `externalEmployer`, and has no `employerId`. A row of a period of service that starts later is not in the file.

`GET /imports/csv/assignments?asOf=` gives the assignments that hold on the date the same way, with the details of that date. It names the period of service by `periodOfServiceId` and the org unit by `orgUnitId`. `validFrom` and `validTo` are the dates of the whole assignment, not of the details.
The files of org units and of assignments have the work location and the cost center of the record itself, not the ones that apply. So a value that comes from a unit above is not copied into the rows.
`GET /imports/csv/reporting-lines?asOf=` gives the reporting lines that hold on the date. It names the assignment by `assignmentId` and the manager by `managerPersonId`.
`GET /imports/csv/unit-roles?asOf=` gives the roles that hold on the date. It names the period of service by `periodOfServiceId` and the unit by `orgUnitId`.
`GET /imports/csv/qualifications` gives every qualification, also those that expired. With `asOf`, it gives only those that hold on the date.
`GET /imports/csv/external-ids` gives every ID of every system. The ID of the system that made a resource is in the file of the resource too. In a file, `#CLEAR` in `externalId` removes the stored ID.
`GET /imports/csv/change-orders` gives every change order, newest effective date first.
The kinds, the definitions of attributes, the hierarchies, the people, the IDs of other systems, and the change orders have no date. So `ref-kinds`, `attribute-definitions`, `hierarchies`, `people`, `external-ids`, and `change-orders` take no `asOf`. A read of one of them with `asOf` fails with 400 and `csv.export_no_date`, so that no date is dropped.
`header` takes only `en` or `ja`, and the default is `en`. Another value, such as `JA` or `fr`, fails with 400 and `invalid.choice`, which names `header` in `field` and the value in `value`.
The server writes a file while it reads the rows in pages, so a large list is never in memory as a whole. The response has no `Content-Length`. A request that is bad gets its error before the first byte. A failure after that, such as a statement that PostgreSQL stops, cannot change the status any more. It ends the response early, and an HTTP client reports a response that is not complete. Do not load such a file.
The query has `effectiveDate`, and optionally `dryRun` and `source`.
Another query parameter fails with 400 and `invalid.unknown_parameter`, and nothing is written. The case of each letter counts, so `dryrun=true` fails and is no dry run.
`dryRun` takes only `true` or `false` in lower case, as JSON does. Another value, such as `True`, `1`, or an empty value, fails with 400 and `invalid.type`, and nothing is written.
An empty `effectiveDate` or `source`, or one of only spaces, fails with 400 and `invalid.blank`, which names the parameter.
The content type is `text/csv`.

```sh
curl -X POST \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: text/csv; charset=UTF-8" \
  --data-binary @org-units.csv \
  "$KEYCLOAK/admin/realms/$REALM/fuhito/imports/csv/org-units?effectiveDate=2026-04-01&dryRun=true"
```

### Rules for files

- The first row has the column names, in English or in Japanese. Columns can be in any order.
- A column name is read as it is. A name with spaces around it, such as ` name` or `名称:en `, is an unknown column and fails the file with `csv.bad_column`.
- A column that is not needed can be left out.
- The file is UTF-8, with or without a byte order mark. For another encoding, name it in the `charset` of the content type, for example `text/csv; charset=Shift_JIS`. fuhito does not guess the encoding.
- A file that is not valid in its charset fails with `csv.bad_encoding`, and nothing is written. The error has the charset, and the line, the offset, and the hex of the first bad bytes. The offset is the position in the file, counted from 0. A file that a spreadsheet saved in Shift_JIS fails in this way when the content type names no `charset`.
- Unless the charset is UTF-16 or UTF-32, a file that starts with the bytes `FF FE` or `FE FF`, or has a `00` byte on its first line, fails with `csv.bad_encoding` too. Such a file is most likely UTF-16. A `00` byte after the first line is NUL in a cell, which fails with `invalid.character` and names the column.
- An unknown charset fails with `csv.bad_charset`.
- A cell can be in double quotes. A quoted cell can hold commas and line breaks.
- A cell of a list separates its items with `|`, for example `W1|W2`. This is the rule for `successorExternalIds`, `successorIds`, and the columns of attributes with `multiple`, in a file to load and in every CSV export. A JSON import document keeps its arrays. In an item, `\|` is a `|` and `\\` is a `\`. A `\` before any other character fails with `csv.bad_escape`. For example, the two external IDs `100|2024` and `200|2024` are the cell `100\|2024|200\|2024`.
- An empty item fails with `csv.empty_item`, for example in `a||b`, `|a`, or `a|`. An item is read as it is, as a cell is. So the item ` ` in `a| |b` fails with `invalid.blank`, and the item `b ` in `a|b ` fails as such a text in a JSON row does. An empty cell keeps the stored list, and `#CLEAR` removes it.
- A row with more cells than the header fails with `csv.too_many_cells`, unless the extra cells are empty. A cell of only spaces is not empty. This is usually a comma that should have been in quotes.
- **An empty cell keeps the stored value.** An empty parent keeps the stored parent, also one with no external ID of the source.
- A cell is read as it is. The import removes no spaces from a cell. A cell of only spaces fails the row with `invalid.blank`, which names the column, as a text of only spaces in a JSON row does. A cell with spaces around a text fails as such a text in a JSON row does, for example `Sales ` for a name with `invalid.surrounding_space`, ` 5` for a number with `csv.bad_number`, and ` 2026-04-01` for a date with `invalid.date`. A row whose cells are all empty is left out, but a row of cells of only spaces fails.
- The cell `#CLEAR` removes the stored value.
- A cell that starts with `'` is the text after that `'`. So `'=1+1` is the text `=1+1`, `''x` is the text `'x`, and `'#CLEAR` is the text `#CLEAR`, which removes nothing. Only the first `'` of a cell is taken away. In a cell of a list, it is the first `'` of the cell, not of each item.
- Every CSV export puts a `'` before a text that starts with `=`, `+`, `-`, `@`, a tab, a carriage return, or `'`, and before the text `#CLEAR`. A spreadsheet runs a cell that starts with one of the first six as a formula on the machine of the person who opens the file. With the `'`, it shows the text. A negative number such as `-5` or `-80.5` gets no `'`. So a file of an export loads again with no change. Another program that reads an export takes the first `'` away as the import does.
- A file follows the rule of a JSON row.

| JSON row | CSV cell |
|---|---|
| The key is missing | An empty cell |
| `null` | `#CLEAR` |
| A value | The value |

- True is `true`, `1`, `yes`, `はい`, or `○`. False is `false`, `0`, `no`, `いいえ`, or `×`.
- A number has the form of a number of JSON, as in a JSON row. It has only the digits 0 to 9, no `+` in front, and no `0` in front of another digit. A decimal has digits on both sides of its point, and may have an exponent, such as `5E1`. Another cell fails the row with `csv.bad_number`, which names the column in `field` and the cell in `value`. So `５`, `+5`, `05`, `.5`, and `5.` fail. Java would read them as numbers. A whole number such as `displayOrder` has no point and no exponent. This holds for `displayOrder`, `workPercent`, `allocationPercent`, and the columns of attributes of the type `NUMBER`. A cell with spaces around a number, such as ` 5`, fails too, because the import reads every cell as it is.
- A name in another language has its own column, for example `name:en` or `名称:en`.
- The language of a column is a tag in the form that `java.util.Locale.toLanguageTag()` gives back, as in a REST write. A row with a cell in a column such as `name:JA` or `name:en-us` fails with `invalid.language_tag`, which names the column in `field` and the tag in `value`. An empty cell gives no language.
- In a file of org units, `name`, `shortName`, and `phoneticName` are the names of the primary language, which `primaryLanguage` names. A new unit needs `primaryLanguage`. `name:en`, `shortName:en`, and `phoneticName:en` are the names of one language. `name:en` with `#CLEAR` removes that language. A CSV export leaves the columns of a language empty for a unit whose primary language it is.
- A file of people has the names in the same way, with `primaryLanguage`, `name`, `phoneticName`, `name:en`, and `phoneticName:en`. A row with a name needs `primaryLanguage`, unless the person has a primary language already.
- A file of reference items has the names in the same way, with `primaryLanguage`, `name`, and `name:en`. A new item needs `primaryLanguage`. A row for a stored item keeps the primary language of the names of its date when the cell is empty.
- A file of kinds of reference data has the names in the same way, with `primaryLanguage`, `name`, and `name:en`. A new kind needs `primaryLanguage`. A row for a stored kind keeps its primary language when the cell is empty.
- A row gives each name of the primary language in one of two columns, the column with no language or the column of that language. A row that fills both fails with `invalid.duplicate_language`. For example, a row with `ja` in `primaryLanguage` fails when it has a cell in `name` and in `name:ja`. A row with an empty `primaryLanguage` takes the primary language that is stored. The error names the column of the language as the file writes it in `field`, such as `名称:ja`, and its language in `value`.
- `#CLEAR` counts as a cell there. So `#CLEAR` in one of the two columns fails with a value or `#CLEAR` in the other. An empty cell in one of them leaves the name to the other. For example, with `ja` as the primary language, `#CLEAR` in `shortName:ja` and an empty `shortName` remove the short name. Each name has its own two columns, so a row may fill `name` and `shortName:ja`. A CSV export leaves the column of the primary language empty, so it loads again.
- A row that removes a language with `#CLEAR` in `name:en` leaves the other names of that language empty, such as `shortName:en` and `phoneticName:en`. A row that fills one of them fails with `csv.clear_conflict`, in any order of the columns. `#CLEAR` counts as a cell there too. When the language is the primary one, `shortName` and `phoneticName` are names of it as well. For example, with `ja` as the primary language, `#CLEAR` in `name:ja` and a cell in `shortName` fail. The error names the column of the other name as the file writes it in `field`, such as `略称:en`, and its language in `value`. A file of reference items or kinds has only `name`, so this cannot happen there.
- A column `attributes.<name>` sets an attribute that the realm defined for the resource of the list, for example `attributes.beds`. The cell is read by the type of the definition. The cell of a definition with `multiple` is a list, for example `night|icu`, and each item is read by the type of the definition. Other attributes keep what is stored. A column of an attribute with no definition is rejected.
- The cell `fillValue` of a file of attribute definitions is read in the same way, by the type and `multiple` of the row. A row of a stored definition that leaves them empty has the stored ones.

### Columns

Kinds of reference data.

| English | Japanese |
|---|---|
| `id` | `ID` |
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `code` | `コード` |
| `primaryLanguage` | `主言語` |
| `name` | `名称` |

Attribute definitions.

| English | Japanese |
|---|---|
| `id` | `ID` |
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `target` | `対象` |
| `name` | `名称` |
| `type` | `型` |
| `refKind` | `参照の種類` |
| `multiple` | `複数` |
| `required` | `必須` |
| `fillValue` | `値のない行に入れる値` |

Hierarchies.

| English | Japanese |
|---|---|
| `id` | `ID` |
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `code` | `コード` |
| `name` | `名称` |

Reference items.

| English | Japanese |
|---|---|
| `id` | `ID` |
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `kind` | `種類` |
| `code` | `コード` |
| `primaryLanguage` | `主言語` |
| `name` | `名称` |
| `displayOrder` | `表示順` |
| `active` | `有効` |
| `unitCategory` | `組織分類` |
| `actingHead` | `代行` |
| `validFrom` | `開始日` |

Org units.

| English | Japanese |
|---|---|
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `code` | `コード` |
| `primaryLanguage` | `主言語` |
| `name` | `名称` |
| `shortName` | `略称` |
| `phoneticName` | `よみがな` |
| `unitType` | `組織種別` |
| `workLocation` | `勤務地` |
| `costCenter` | `コストセンター` |
| `parentExternalId` | `親の外部ID` |
| `parentId` | `親のID` |
| `id` | `ID` |
| `displayOrder` | `表示順` |
| `validFrom` | `開始日` |
| `validTo` | `終了日` |
| `successorExternalIds` | `後継の外部ID` |
| `successorIds` | `後継のID` |
| `organizationAlias` | `Organizationの別名` |
| `timeZone` | `タイムゾーン` |
| `dayStart` | `日の始まり` |

Parents in hierarchies.

| English | Japanese |
|---|---|
| `hierarchy` | `階層` |
| `source` | `ソース` |
| `orgUnitExternalId` | `組織の外部ID` |
| `orgUnitId` | `組織のID` |
| `parentExternalId` | `親の外部ID` |
| `parentId` | `親のID` |

People.

| English | Japanese |
|---|---|
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `username` | `ユーザー名` |
| `userId` | `ユーザーID` |
| `primaryLanguage` | `主言語` |
| `name` | `名称` |
| `phoneticName` | `よみがな` |
| `validFrom` | `開始日` |
| `id` | `ID` |

Periods of service.

| English | Japanese |
|---|---|
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `username` | `ユーザー名` |
| `userId` | `ユーザーID` |
| `staffNumber` | `職員番号` |
| `employmentType` | `雇用形態` |
| `grade` | `等級` |
| `status` | `状態` |
| `leaveReason` | `休職理由` |
| `workPercent` | `勤務割合` |
| `contractEndDate` | `契約期間満了日` |
| `validFrom` | `開始日` |
| `validTo` | `終了日` |
| `endReason` | `終了理由` |
| `employerExternalId` | `雇用主の外部ID` |
| `personExternalId` | `人の外部ID` |
| `id` | `ID` |
| `employerId` | `雇用主のID` |
| `externalEmployer` | `外部の雇用主` |
| `personId` | `人のID` |
| `continuesPeriodOfServiceExternalId` | `引き継ぎ元の在籍期間の外部ID` |
| `continuesPeriodOfServiceId` | `引き継ぎ元の在籍期間のID` |

Assignments.

| English | Japanese |
|---|---|
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `periodOfServiceExternalId` | `在籍期間の外部ID` |
| `orgUnitExternalId` | `組織の外部ID` |
| `jobTitle` | `役職` |
| `occupation` | `職種` |
| `assignmentKind` | `所属区分` |
| `workLocation` | `勤務地` |
| `costCenter` | `コストセンター` |
| `head` | `長` |
| `primary` | `主務` |
| `allocationPercent` | `配分割合` |
| `displayOrder` | `表示順` |
| `validFrom` | `開始日` |
| `validTo` | `終了日` |
| `id` | `ID` |
| `periodOfServiceId` | `在籍期間のID` |
| `orgUnitId` | `組織のID` |

Reporting lines.

| English | Japanese |
|---|---|
| `id` | `ID` |
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `assignmentExternalId` | `所属の外部ID` |
| `assignmentId` | `所属のID` |
| `managerPersonExternalId` | `上司の人の外部ID` |
| `managerPersonId` | `上司の人のID` |
| `managerUsername` | `上司のユーザー名` |
| `kind` | `種類` |
| `validFrom` | `開始日` |
| `validTo` | `終了日` |

Roles over org units.

| English | Japanese |
|---|---|
| `id` | `ID` |
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `periodOfServiceExternalId` | `在籍期間の外部ID` |
| `periodOfServiceId` | `在籍期間のID` |
| `orgUnitExternalId` | `組織の外部ID` |
| `orgUnitId` | `組織のID` |
| `role` | `ロール` |
| `includesDescendants` | `下位の組織も含む` |
| `validFrom` | `開始日` |
| `validTo` | `終了日` |

Qualifications.

| English | Japanese |
|---|---|
| `id` | `ID` |
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `personExternalId` | `人の外部ID` |
| `personId` | `人のID` |
| `username` | `ユーザー名` |
| `kind` | `種類` |
| `number` | `番号` |
| `validFrom` | `開始日` |
| `validTo` | `終了日` |

IDs of other systems.

| English | Japanese |
|---|---|
| `resourceType` | `リソースの種類` |
| `resourceId` | `リソースのID` |
| `source` | `ソース` |
| `externalId` | `外部ID` |

Change orders.

| English | Japanese |
|---|---|
| `id` | `ID` |
| `externalId` | `外部ID` |
| `source` | `ソース` |
| `number` | `番号` |
| `kind` | `種類` |
| `title` | `件名` |
| `note` | `備考` |
| `orderDate` | `発令日` |
| `effectiveDate` | `発効日` |
| `approverUserId` | `承認者のユーザーID` |
| `approverUsername` | `承認者のユーザー名` |
| `requesterUserId` | `申請者のユーザーID` |
| `requesterUsername` | `申請者のユーザー名` |
| `externalReference` | `外部の参照` |
| `orgUnitId` | `組織のID` |
| `orgUnitExternalId` | `組織の外部ID` |

A row for a stored period of service may leave out the user.
A row that leaves out `leaveReason` keeps the stored reason while the status stays `ON_LEAVE`.
A row for a stored assignment may leave out the period of service and the org unit.

## The report

```json
{
  "dryRun": false,
  "applied": false,
  "counts": {"orgUnits": {"created": 1, "changed": 0, "unchanged": 0}},
  "errors": [
    {"list": "orgUnits", "row": 2, "line": 5, "error": "import.parent_unknown",
     "params": {"parentExternalId": "NOPE"}, "message": "..."}
  ]
}
```

- The status is 200 when the rows were written, and for a dry run with no errors.
- The status is 400 when a row failed. Nothing was written then.
- `row` counts the data rows from 0. `line` is the line of the CSV file, counted from 1.
- The language of `message` follows the `Accept-Language` header.

## Change orders

With `?changeOrder={id}`, every write of the import belongs to that change order.
Each write has its own entry in the change log.

## What an import does not do

- It does not end things that are missing from the file. A row must carry an end date.
- It does not create Keycloak users.
- It does not change the staff number of a stored period of service. The number belongs to the employment. A row of a stored period of service with another number fails with `import.staff_number_mismatch`. For a masked person, it fails with `person.masked`.
- It does not move an assignment to another org unit. End it and add a new one.
- One CSV file is one transaction. Four files are four transactions. Use JSON to load several lists at once.
- An import, also a dry run, keeps the other writes of the realm waiting until it ends. It waits for the writes that run when it starts. Reads go on. The removal of a user or of an organization in Keycloak, and a change of the name of a user, wait 5 seconds by default and then fail. See "A change in Keycloak that waits for a bulk write" in [keycloak-integration.md](keycloak-integration.md).

## How long an import holds the realm

An import is one transaction. It holds the lock of its realm alone from its start to its end.

- The other writes of the realm wait for it. Each one that waits holds a connection of the pool that Keycloak shares with every realm. A write that waits past the time limit of a statement fails with 503. See "The time limit of a statement" in [keycloak-integration.md](keycloak-integration.md).
- An import has no limit of rows of its own. Its body has at most 10 MiB, also when the limit of Keycloak is higher. See "Request bodies" in [keycloak-integration.md](keycloak-integration.md).
- Keycloak ends a transaction after 300 seconds by default. An import that runs longer fails with the status 500 and writes nothing. The server option `transaction-default-timeout` of Keycloak sets that time.
- On a test machine, a file of 10 MiB with new rows took 24 seconds. A file that changes stored assignments takes much longer for each row, and one of 10 MiB did not end in 300 seconds. See [performance.md](performance.md#an-import-at-the-body-limit-of-keycloak).
- So send a large load in several files, and at a time when few other writes come. A dry run holds the lock as long as the import itself.

## Export and restore

An export takes every stored row of a realm out, with every period. A restore loads it into a realm that has no data of the extension, or in place of the data of a realm.
This copies a realm to a test environment, moves it to another Keycloak, or brings it back after its data was lost or changed by mistake. It is not the import above, which describes one date.

- `GET /export/{list}` reads one list in pages, ordered by ID. Follow the `Link` header to the end. The lists are `ref-kinds`, `ref-items`, `attribute-definitions`, `hierarchies`, `org-units`, `people`, `periods-of-service`, `assignments`, `reporting-lines`, `unit-roles`, `qualifications`, `external-ids`, `change-orders`, and `erasures`.
- Put the lists together under their names in camel case, such as `refKinds`, with `"format": "fuhito.export.v1"`. `POST /restore` takes that document.
- A restore needs the role `fuhito-restore`, with or without `replace`. The role `fuhito-manage` is not enough, because a restore can replace every row of the realm, and it sets what no other write sets. See "Roles" in [keycloak-integration.md](keycloak-integration.md).
- A restore takes the whole document in one request, and runs in one transaction. Keycloak refuses a body of more than 10 MiB with 413 and an empty body. An export of about 5,000 rows of each list is that large. A larger export needs three settings of Keycloak. Each has a margin of about 50% over what was measured.
  - The raw Quarkus property `quarkus.http.limits.max-body-size` in `conf/quarkus.properties` must be 1.5 times the size of the document. It holds for every request to Keycloak, also for those with no login. The other endpoints of the extension keep their limit of 10 MiB. So raise it only for the restore if you can.
  - The restore holds the whole document in memory until it ends. Keycloak needs about 150 MB plus 7 times the size of the document of heap, beyond what it uses otherwise.
  - `transaction-default-timeout` is 5 minutes by default. It must be 1.5 times the time of the restore.

  For example, an export of 50,000 rows of each list was 105 MB. Its restore took up to 268 s on a test machine with 2 CPUs. It needs `quarkus.http.limits.max-body-size=160M`, about 900 MB of heap, and `--transaction-default-timeout=7m`.
- A reference item has every period of its names in `versions`, each with `primaryLanguage` and `names`. A restore needs them.
- A person has every period of its names in `versions` the same way. A person with no names has none.
- A period of service has `employerId`, the ID of its legal entity, or `externalEmployerId`, the ID of the reference item of its external employer. A row with both fails with 400 and `restore.bad_value`, as the rules below say.
- A restore keeps every ID, so products that stored IDs find the same resources. It writes all or nothing. The default hierarchy of the export takes the place of the one of the empty realm, with its ID and its name.
- It fails with `restore.realm_not_empty` when the realm has any data of the extension. So a restore into the wrong realm does not remove its data.
- With `?replace=true`, the restore first deletes every row of the extension in the realm, in the same transaction. The realm is then as it was at the export. The change log stays, with the changes after the export. The runs of jobs stay too. A replace asks for the permission to manage each organization that a unit was linked to before it.
- It checks the export before it writes. A row that names a row that the export does not have fails with 400 and `restore.reference_unknown`. So a restore never links to the rows of another realm. The error names the `list`, the `field`, and the `value`. A parent link names its hierarchy by `code`, so the export must have a hierarchy with that code. The default hierarchy needs no row, because every realm has it. For example, `{"list": "org-units", "field": "hierarchy", "value": "race"}`.
- A row that is `null`, or a row with no value that its table needs, fails with 400 and `restore.bad_value` before anything is written. Such a value is one that an export always has, such as the ID of the row, `validFrom`, the person of a period of service, or `attributes`, which is `{}` when it has none. The `parents` and the `successors` of an org unit are such values too, and are `[]` when it has none. The error names the `list`, the `id` of the row when it has one, and the `field`. A value that cannot be read also fails with `restore.bad_value`.
- A date must be one that a write takes, in the form `YYYY-MM-DD` from `0001-01-01` to `9999-12-31`. Another date fails with 400 and `invalid.date` before anything is written, as in a write, and an empty one fails with `invalid.blank`. Such an error names the field with its path, such as `orgUnits[0].versions[0].validFrom`. It has no `list` and no `id`, because the document is not read yet. A time, such as `createdAt`, must be on such a date in UTC, in the form that an export gives, as the rules below say. Another time fails with 400 and `restore.bad_value` before anything is written. The error names the `list`, the `id` of the row, and the `field`.
- A time must not be after the time of the restore. The times are `createdAt` and `announcedAt` of a change order, `maskedAt` of a person, and `erasedAt` of an erasure. Each is the time of something that happened, and the server writes it from its clock. So no export has a time in the future, and such a time fails with 400 and `restore.bad_value` before anything is written. The error names the `list`, the `id` of the row, and the `field`. A date, such as `validFrom` or `effectiveDate`, may be in the future, because it can be a plan. A restore has no margin for clocks that differ. When the clock of the server of the restore is behind the clock of the server of the export, a row that was written just before the export can fail. It passes once the clock reaches its time.
- An ID must have the form that the extension gives to a new resource. That is the text of a UUID in lower case, such as `9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e`. This holds for the ID of a row, for the ID of a row inside a row, and for an ID by which a row names another row, such as `parentId` or `resourceId`. Another text fails with 400 and `invalid.id` before anything is written, as in a write. The error names the field with its path, such as `orgUnits[0].versions[0].id`, and the text in `value`. It has no `list` and no `id`, because the document is not read yet. Other calls rely on this form. For example, a list could not give the page after a row with the ID `a__b`, and a resource with the ID `count` could not be read, because that path gives a count. The `externalId` of the list `external-ids` is the ID of another system, so it takes any text that a write takes.
- `validTo` is the first date after a period, so it must be after `validFrom`, as in a write. A row whose `validTo` is on or before its `validFrom` fails with 400 and `restore.bad_value` before anything is written. This holds for every row with a period. These are the names of reference items, the versions and the parents of org units, the periods of service and their terms, the rows of assignments, the reporting lines, the unit roles, and the qualifications. The error names the `list`, the `id` of the row, and the field `validTo`, for example `{"list": "period-of-service-terms", "id": "t-1", "field": "validTo"}`. Names with no `validFrom` hold from the start, so any `validTo` fits them.
- An empty text, a text of only spaces, or an empty array fails with 400 and `invalid.blank`, as in a row of an import. This holds for every value of every row, also for the names and the attributes. The error names the `list` and the `id` of the row, and the `field`, for example `attributes.beds`. A row inside a row has its own list, such as `org-unit-versions` for a version of an org unit. A list of such rows, such as `parents`, may be empty. An export has no such value, because every write rejects it.
- A text with NUL (U+0000) or with half of a surrogate pair fails with 400 and `invalid.character`, as in a row of an import. This holds for every text of every row, also for the names, the attributes, and the keys of the attributes. The error names the `list`, the `id` of the row, the `field`, and the `codePoint`.
- A document that gives one key twice in one object fails with 400 and `invalid.duplicate_key`, as an import does. The error names the key with its path in the document, such as `orgUnits[0].versions[0].names.ja`. It has no `list` and no `id`, because the document is not read yet.
- A key that the document does not have fails with 400 and `invalid.unknown_key`, as an import does. The error names the key with its path, such as `orgUnits[0].versions[0].unknownKey` or `periodsOfService[0].terms[0].unknownKey`. It has no `list` and no `id` either. Nothing is written.
- A value of another JSON type than its field fails with 400 and `invalid.type`, as an import does. The error names the field with its path, such as `refItems[0].displayOrder`, and the type of the field, such as `integer`. It has no `list` and no `id` either. Nothing is written. `null` fails for a flag, such as `active` or `head`, and for `displayOrder`, because a row that leaves them out gets false or 0. A number such as `workPercent` takes `80.0` as well as `80.00`, because a JSON tool keeps the value of a number and not its text. The values of `attributes` keep their JSON type.
- A whole number outside the range of its field fails with 400 and `invalid.out_of_range`, as an import does. The error names the field with its path, such as `orgUnits[0].versions[0].displayOrder`, and the limits in `min` and `max`. `displayOrder` takes a number from -2147483648 to 2147483647, and `version` a number from -9223372036854775808 to 9223372036854775807. A number with more than 1000 characters fails with 400 and `invalid.too_long`. A number whose exponent is too large or too small to read fails with 400 and `invalid.number`. These errors have no `list` and no `id` either. Nothing is written.
- A `version` must be from 1 to 9007199254740991. A write gives 1 to a new resource and counts it up by one, so no write gives a version below 1. 9007199254740991 is the largest whole number that a client in JavaScript reads exactly, and the writes after a restore can count it up far beyond it. Another version fails with 400 and `restore.bad_value` before anything is written. The error names the `list`, the `id` of the row, and the field `version`, for example `{"list": "hierarchies", "id": "h-1", "field": "version"}`. A row with no `version` starts at 1.
- The attributes of every row and every version must meet the definitions of the export, with every rule of a write. A name has a definition of the target of the row. A value has the type of its definition, so a number of the type `NUMBER` is one that a 64-bit floating point number gives back as the same number, and `1e400` or `50.000000000000001` fails. A definition with `multiple` takes only a list, and one with no `multiple` takes no list. A value of the type `REF_ITEM` is the `code` of a reference item of the export of the `refKind` of the definition. A definition with `required` has a value in every row and every version, also a past one. A row that breaks a rule fails with 400 and `restore.bad_value` before anything is written. The error names the `list`, the `id` of the row, the attribute in `field`, such as `attributes.beds`, and the error of the write in `rule`, such as `attribute.unknown`. The rules are in the table below. A restore checks against the definitions and the items of the export, and not against those of the realm that it replaces. A name with null that has a definition fails the same way, with the attribute in `field` and no `rule`, because a write stores the attributes without it and an export never gives one.
- A text longer than its column fails with 400 and `restore.bad_value` before anything is written. The length counts characters, as the column does. This holds for every text of every row, also for a row inside a row. A value that a write checks by a rule of its own must pass that rule too, and fails the same way. Such values are the codes, such as `code`, `source`, `staffNumber`, and the `number` and `kind` of a change order. They are also the names, such as the `name` of a hierarchy, the `title` of a change order, and the `number` of a qualification. The others are the `name` of an attribute definition, `externalId`, the `externalReference` of a change order, `workPercent`, `allocationPercent`, and the `timeZone` and `dayStart` of an org unit. A text with spaces around it fails one of these rules, as in a write. The error names the `list`, the `id` of the row, and the `field`.
- Two rows of a list with the same ID fail with 400 and `restore.duplicate` before anything is written. This holds for the rows inside a row too, such as the versions of org units, and for both `assignmentId` and `rowId` of assignments. Two rows with the same unique key of the database fail the same way. These are the keys.

  | List | Key | `field` |
  |---|---|---|
  | `ref-kinds` | `code` | `code` |
  | `ref-items` | `kind` and `code` | `code` |
  | `attribute-definitions` | `target` and `name` | `name` |
  | `hierarchies` | `code` | `code` |
  | `org-units` | the Keycloak organization of `organizationAlias` | `organizationAlias` |
  | `org-unit-successions` | `successorId` in one org unit | `successorId` |
  | `people` | the Keycloak user of `username`. Keycloak finds a user by a username in any case, so `nurse` and `Nurse` name one user. | `username` |
  | `external-ids` | `resourceType`, `source`, and `externalId` | `externalId` |
  | `external-ids` | `resourceType`, `resourceId`, and `source` | `source` |
  | `change-orders` | `number` | `number` |
  | `erasures` | `personId` | `personId` |

  A key with no value, such as a change order with no `number`, is no key.
- Two rows that must not be valid on the same date fail with 400 and `restore.overlap` before anything is written. A write keeps these rules too.

  | List | Rows that must not share a date | `field` |
  |---|---|---|
  | `ref-item-names` | the names of one reference item. Names with no `validFrom` hold from the start. | `validFrom` |
  | `person-names` | the names of one person. Names with no `validFrom` hold from the start. | `validFrom` |
  | `org-unit-versions` | the versions of one org unit | `validFrom` |
  | `org-unit-versions` | the versions of any org units with the same `code` | `code` |
  | `org-unit-parents` | the parents of one org unit in one `hierarchy` | `hierarchy` |
  | `period-of-service-terms` | the terms of one period of service | `validFrom` |
  | `assignments` | the rows of one assignment | `validFrom` |
  | `assignments` | the rows of one period of service with `"primary": true` | `primary` |
  | `unit-roles` | the roles with the same `periodOfServiceId`, `orgUnitId`, and `roleId` | `roleId` |

  `validTo` is the first date after a period. So a row may start on the `validTo` of the row before it.
- Both errors name the `list`, the `id` of the row, the `field`, and the `other` row. The row is the later one in the export, or for an overlap the one that starts later. For example, `{"list": "org-unit-versions", "id": "v-2", "field": "validFrom", "other": "v-1"}`. An export never has such rows, because every write keeps the rules.
- A row that breaks another rule of a write fails with 400 and `restore.bad_value` before anything is written. Such a rule is on a choice, such as the `status` of terms, on the fields of one row, such as the names, or between rows. For example, a row of an assignment must lie inside its period of service, and the grade of terms must be a reference item of the kind `GRADE`. A restore checks the document against itself, because the document is all the data of the realm. The error names the `list`, the `id` of the row, and the `field`. When a write has an error for the rule, `rule` names it. For example, `{"list": "assignments", "id": "r-1", "field": "validTo", "rule": "assignment.outside_period_of_service"}`. A row that does not lie inside another row names `validFrom` when it starts too early, and `validTo` when it ends too late. These are the rules.

  | List | Rule | `field` | `rule` |
  |---|---|---|---|
  | `ref-kinds` | The code is not the code of a fixed kind in any case, such as `grade` or `GRADE`. The items of such a kind would not be the items of the fixed kind. | `code` | `ref_kind.code_taken` |
  | `ref-kinds`, `ref-item-names`, `org-unit-versions`, `person-names` | The names keep the rules of a write. `primaryLanguage` is a language tag and a key of `names`. Each key of `names` is a language tag. A tag is in the form that `java.util.Locale.toLanguageTag()` gives back, so `JA` and `en-us` fail with `invalid.language_tag`. Each name has `name`, of 255 characters at most. Each name, such as `name`, `shortName`, and `phoneticName`, has no spaces around it and no hidden character. A person may have no `versions`, but each of them has names. | `primaryLanguage`, `names`, or the field of the name, such as `names.ja.name` | The error of the write, such as `invalid.language_tag`, `invalid.primary_language`, `invalid.surrounding_space`, or `invalid.hidden_character` |
  | `hierarchies`, `change-orders`, `qualifications`, `org-units`, `external-ids` | The `name` of a hierarchy, the `title` and the `externalReference` of a change order, the `number` of a qualification, the `timeZone` and the `dayStart` of an org unit, and `externalId` have no spaces around them. A write rejects them with `invalid.surrounding_space`. | `name`, `title`, `externalReference`, `number`, `timeZone`, `dayStart`, `externalId` | None |
  | `hierarchies`, `change-orders`, `qualifications`, `attribute-definitions`, `external-ids` | The `name` of a hierarchy and of an attribute definition, the `title` of a change order, the `number` of a qualification, and `externalId` have no hidden character. A write rejects them with `invalid.hidden_character`. | `name`, `title`, `number`, `externalId` | None |
  | `external-ids` | `externalId` is in the Unicode form NFC. A write rejects another form with `invalid.not_nfc`. | `externalId` | None |
  | `change-orders`, `people`, `erasures` | A time is in the form that an export gives. It is in UTC and ends with `Z`, such as `2024-03-01T00:00:00Z`. A fraction of a second has 3 digits when it is a whole number of milliseconds, such as `.120`. It has 6 digits otherwise, such as `.000100` or `.123456`. A time on a whole second has no fraction. So an offset such as `+09:00`, a fraction such as `.12` or `.000`, and more than 6 digits of a second fail. A restore stores the moment of a time, and the next export gives it in this form. PostgreSQL keeps microseconds, so more digits would also store another moment. | `createdAt`, `announcedAt`, `maskedAt`, `erasedAt` | None |
  | `change-orders`, `people`, `erasures` | A time is not after the time of the restore. | `createdAt`, `announcedAt`, `maskedAt`, `erasedAt` | None |
  | `ref-items`, `org-unit-versions`, `people`, `period-of-service-terms`, `assignments`, `qualifications` | The attributes of a row are at most 64 KiB as JSON. | `attributes` | `attribute.too_large` |
  | `ref-items`, `org-unit-versions`, `people`, `period-of-service-terms`, `assignments`, `qualifications` | Each name of the attributes has a definition of the export for the target of the row, such as `PERSON` for `people`. | The attribute, such as `attributes.beds` | `attribute.unknown` |
  | `ref-items`, `org-unit-versions`, `people`, `period-of-service-terms`, `assignments`, `qualifications` | Each value has the type of its definition. A list is given only for a definition with `multiple`, and each of its elements has the type. A code of the type `REF_ITEM` names a reference item of the export of the `refKind` of the definition. | The attribute, such as `attributes.beds` | `attribute.bad_value` |
  | `ref-items`, `org-unit-versions`, `people`, `period-of-service-terms`, `assignments`, `qualifications` | A value of the type `STRING`, and each element of a list of them, has no spaces around it. | The attribute, such as `attributes.note` | `invalid.surrounding_space` |
  | `ref-items`, `org-unit-versions`, `people`, `period-of-service-terms`, `assignments`, `qualifications` | Each definition with `required` has a value in the row. This holds for every version, also a past one. | The attribute, such as `attributes.beds` | `attribute.required` |
  | `ref-items` | The kind is in the form of a code, and it is a fixed kind or the `code` of a kind of the export. | `kind` | `invalid.code`, `invalid.kind` |
  | `ref-items` | Only a unit type has `unitCategory`, and only an assignment kind has `actingHead`. | The field, such as `unitCategory` | `ref_item.unit_category_kind`, `ref_item.acting_head_kind` |
  | `ref-items` | A unit type has a `unitCategory`, and it is a choice of a write, such as `LEGAL_ENTITY`. | `unitCategory` | `invalid.required`, `invalid.choice` |
  | `ref-items` | An item has names. | `versions` | None |
  | `ref-item-names` | The names of an item have no gaps. Names with no `validFrom` hold from the start. | `validFrom` | None |
  | `ref-item-names` | The last names of an item have no end. | `validTo` | None |
  | `person-names` | The names of a person have no gaps. Names with no `validFrom` hold from the start. | `validFrom` | None |
  | `person-names` | The last names of a person have no end. | `validTo` | None |
  | `attribute-definitions` | `target` and `type` are choices of a write, such as `PERSON` and `STRING`. | `target`, `type` | `invalid.choice` |
  | `attribute-definitions` | `refKind` is a fixed kind or the `code` of a kind of the export. | `refKind` | `invalid.choice` |
  | `attribute-definitions` | A definition of the type `REF_ITEM` has `refKind`, and a definition of another type has none. | `refKind` | `attribute.ref_kind` |
  | `org-units` | A unit has versions. | `versions` | None |
  | `org-unit-versions` | The unit type is a reference item of the kind `UNIT_TYPE`. | `unitTypeId` | `org_unit.unit_type_unknown` |
  | `org-unit-versions`, `assignments` | The work location is a reference item of the kind `WORK_LOCATION`, and the cost center one of the kind `COST_CENTER`. | `workLocationId`, `costCenterId` | `ref_item.unknown` |
  | `org-unit-versions` | The versions of a unit have no gaps. The life of a unit is from the start of its first version to the end of its last. | `validFrom` | None |
  | `org-unit-parents` | A parent link lies inside the life of its unit. | `validFrom`, `validTo` | None |
  | `org-unit-parents` | The parent exists on every date of the link. | `validFrom`, `validTo` | `org_unit.parent_not_valid` |
  | `org-unit-parents` | No unit is below itself on any date, in any hierarchy. | `parentId` | `org_unit.cycle` |
  | `org-unit-parents` | In the default hierarchy, a rollup unit has no parent and no child, and the parent of a line unit is a line unit. | `parentId` | `org_unit.rollup_has_parent`, `org_unit.rollup_has_child`, `org_unit.line_below_lateral` |
  | `org-unit-versions` | A unit that other units follow has an end. The row is the last version. | `validTo` | `org_unit.has_successors` |
  | `org-unit-successions` | A unit ends on the date of the units that follow it. | `effectiveDate` | `org_unit.has_successors` |
  | `org-unit-successions` | A unit that follows exists on the date. | `effectiveDate` | `org_unit.follows_others` |
  | `periods-of-service` | A period of service has `employerId` or `externalEmployerId`, not both. | `externalEmployerId` | `period_of_service.employer_twice` |
  | `periods-of-service` | The external employer is a reference item of the kind `EXTERNAL_EMPLOYER`. | `externalEmployerId` | `period_of_service.external_employer_unknown` |
  | `periods-of-service` | The end reason is a reference item of the kind `END_REASON`. | `endReasonId` | `ref_item.unknown` |
  | `periods-of-service` | Only a period of service with an end has an end reason. | `endReasonId` | `period_of_service.end_reason_without_end` |
  | `periods-of-service` | The employer exists on the first date of the period of service. | `validFrom` | `period_of_service.employer_unknown` |
  | `periods-of-service` | The employer is a legal entity on the first date of the period of service. | `employerId` | `period_of_service.employer_not_legal_entity` |
  | `periods-of-service` | A period of service ends by the end of its employer. | `validTo` | `period_of_service.employer_ends` |
  | `periods-of-service` | The rows of one `employmentId` have the same person, employer, and staff number. The row is the later one in the export. | `employmentId` | `period_of_service.employment_other` |
  | `periods-of-service` | One employment has a `staffNumber` at one employer. Two employers may give one number to two people. The row is the later one in the export. | `staffNumber` | `employment.staff_number_taken` |
  | `periods-of-service` | A period of service continues only a period of service of the same person. | `continuesPeriodOfServiceId` | `period_of_service.continues_other` |
  | `periods-of-service` | A period of service ends by the start of a period of service that continues it. The row is the one that it continues. | `validTo` | `period_of_service.continues_holds` |
  | `periods-of-service` | A person has at most one period of service at one employer on a date. A period of service that continues another one has the rule above instead. | `validFrom` | `period_of_service.overlap` |
  | `periods-of-service` | A period of service has terms. | `terms` | None |
  | `period-of-service-terms` | The status is a choice of a write, such as `ACTIVE`. | `status` | `invalid.choice` |
  | `period-of-service-terms` | The employment type, the grade, and the leave reason are reference items of the kinds `EMPLOYMENT_TYPE`, `GRADE`, and `LEAVE_REASON`. | `employmentTypeId`, `gradeId`, `leaveReasonId` | `ref_item.unknown` |
  | `period-of-service-terms` | The terms cover their period of service with no gaps. The first terms start with the period of service, each terms start at the end of the terms before, and the last terms end with the period of service. | `validFrom`, `validTo` | None |
  | `period-of-service-terms` | Only terms with the status `ON_LEAVE` have a leave reason. | `leaveReasonId` | `period_of_service.leave_reason_not_on_leave` |
  | `period-of-service-terms` | The contract does not end before the terms start. | `contractEndDate` | `period_of_service.contract_end_before_terms` |
  | `assignments` | An assignment has rows. The `id` is the `assignmentId`. | `periods` | None |
  | `assignments` | The job title, the occupation, and the kind are reference items of the kinds `JOB_TITLE`, `OCCUPATION`, and `ASSIGNMENT_KIND`. | `jobTitleId`, `occupationId`, `kindId` | `ref_item.unknown` |
  | `assignments` | The rows of an assignment have no gaps. | `validFrom` | None |
  | `assignments` | The rows of an assignment have one period of service and one org unit, as a write never changes them. | `periodOfServiceId`, `orgUnitId` | None |
  | `assignments` | A row lies inside its period of service. | `validFrom`, `validTo` | `assignment.outside_period_of_service` |
  | `assignments` | A row lies inside the life of its org unit. | `validFrom`, `validTo` | `assignment.org_unit_not_valid` |
  | `reporting-lines` | The kind is a choice of a write, such as `SOLID`. | `kind` | `invalid.choice` |
  | `reporting-lines` | A line lies inside its assignment, from its first row to the end of its last. | `validFrom`, `validTo` | `reporting_line.outside_assignment` |
  | `reporting-lines` | The manager is not the person of the assignment. | `managerPersonId` | `reporting_line.self` |
  | `reporting-lines` | An assignment has at most one solid line on a date. The row is the one that starts later. | `kind` | `reporting_line.solid_exists` |
  | `unit-roles` | A role lies inside its period of service. | `validFrom`, `validTo` | `unit_role.outside_period_of_service` |
  | `unit-roles` | A role lies inside the life of its org unit. | `validFrom`, `validTo` | `unit_role.org_unit_not_valid` |
  | `unit-roles` | The role is a reference item of the kind `UNIT_ROLE`. | `roleId` | `ref_item.unknown` |
  | `qualifications` | The kind is a reference item of the kind `QUALIFICATION`. | `kindId` | `ref_item.unknown` |
  | `external-ids` | The resource type is a choice of a write, such as `ORG_UNIT`. | `resourceType` | `invalid.choice` |
  | `change-orders` | A change order with `announcedBy` has `announcedAt`. Only the announcement sets them, and it sets both. A change order may have `announcedAt` and no `announcedBy`, because an export gives no username for a user of another realm, such as an admin of `master`. | `announcedAt` | None |

  A write of a period of service checks its employer on its first date only. A change of the unit type of the employer from a later date keeps the period of service.
  A write finds a reference item by its kind and its code, so it never takes an item of another kind. A restore names an item by its ID, so it checks the kind.
  A change or a delete of a definition never leaves a stored value that breaks it, and neither does a delete of a reference item. So a realm always meets its definitions, and its own export restores.
- An ID that a row of the database has already, in any realm, fails with 409 and `restore.id_taken`. This holds for the ID of an assignment too. This happens for a copy into a second realm of the same database while the first realm still has the rows. The error names the `list` and not the ID, because the row can be one of another realm.
  An ID is a key of the whole database. So a restore tells its caller that one of its IDs is taken, also by another realm. And a realm that has an ID keeps every other realm of the database from restoring a row with that ID.
- A row that breaks a rule of the database that the restore did not find fails with 409 and `restore.conflict`. The error names the rule in `constraint`, such as `PK_FUHITO_HIERARCHY`. This can happen when another write stores the same row at the same time. Nothing is written.
- Rows name Keycloak users by username. These are the `username` of a person, and the `approver`, the `requester`, and `announcedBy` of a change order. A restore fails with 400 and `restore.username_unknown` before anything is written when the target realm has no user with that name. The error names the `list`, the `id` of the row, the `field`, and the `username`, for example `{"list": "change-orders", "id": "o-1", "field": "approver", "username": "boss"}`. A person whose user Keycloak no longer had is exported with no username, and is restored with no link.
- Masked data stays masked, with the time of the mask. Erased data is not in an export.
- The list of the IDs that a mask or an erase removed, and of the users whose person was erased, is not in an export. A restore keeps the list of the realm, also with `replace=true`. A person of the export keeps an ID or a user that is in the list.
- An erase keeps the ID of the person and the time, and nothing else. The list `erasures` has them. After the load, a restore erases again each person with such a record, also when the export was taken before the erase. So a restore never brings back erased data. A replace keeps these records of the realm.
- A mask comes back as the export has it. A mask keeps the person in use, unlike an erase. So a person who was masked after the export gets the data of the export back. Mask the person again when the data must stay hidden. A restore does not change the users of Keycloak, so a name that a mask cleared there stays cleared.
- An org unit names its Keycloak organization by alias, because the IDs of organizations differ between servers. A restore fails with 400 and `restore.organization_unknown` before anything is written when the realm has no organization with the alias. The error names the `list`, the `id` of the row, the `field`, and the `alias`, for example `{"list": "org-units", "id": "u-1", "field": "organizationAlias", "alias": "x-hospital"}`. It asks for the permission to manage each linked organization, as a link does.
- The change log and the admin events are not part of an export. The restore records one entry, `FUHITO_RESTORE`.
- The export needs the full read permission, because it has the data of people. The restore needs the permission to write.

Checked by `RealmExportIT.anExportLoadsIntoAnEmptyRealmAndGivesTheSameExportAgain`, `RestoreEmptyValuesIT.anExportOfCheckedDataRestoresUnchanged`, `RestoreEmptyValuesIT.anEmptyValueInAnyRowFailsTheRestoreAndNothingIsWritten`, `RestoreMissingValuesIT.aMissingRowOrValueFailsTheRestoreAndNothingIsWritten`, `RestoreLongValuesIT.aValueLongerThanItsColumnFailsTheRestoreAndNothingIsWritten`, `RestoreKeysIT`, `RestoreOverlapsIT`, `RestorePeriodsIT`, `RestoreRulesIT`, `RestoreKindsIT`, `RestoreChoicesIT`, `RestoreAttributesIT`, `RestoreReferencesIT`, and `RestoreValueFormsIT`.
