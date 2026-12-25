# Concepts

This document defines the terms used in this project.
Each term has its Japanese equivalent, so that Japanese readers can map the vocabulary.

## Scope of a realm

One realm holds one legal entity or several, such as a company, a medical corporation, or a group of companies.
All data in this document belongs to one realm.

## Structure

| Term | Japanese | Meaning |
|---|---|---|
| Org Unit | 組織単位、部署 | A node in the organization tree. A hospital, a department, a ward, a team, and a committee are all org units. |
| Unit Type | 組織種別 | The kind of an org unit, for example "hospital" or "department". Each realm defines its own list. |
| Hierarchy | 階層 | A named tree of org units. Each realm has one default hierarchy. More hierarchies put the same units in other trees, such as regions that gather branches of several divisions. |
| Ordinary Unit | 通常組織 | An org unit whose unit type has the `unitCategory` `ORDINARY_UNIT`, or that has no unit type, such as a department, a ward, or a branch. A unit is an ordinary unit, a legal entity, a lateral unit, or a rollup unit on a date, and only one of them. `GET /org-units?unitCategory=ORDINARY_UNIT` lists the ordinary units. |
| Legal Entity | 法人 | An org unit whose unit type has the `unitCategory` `LEGAL_ENTITY`, such as a company or a medical corporation. A realm can have several. `GET /org-units?unitCategory=LEGAL_ENTITY` lists them. |
| Lateral Unit | 横断組織 | An org unit outside the line organization, such as a committee, a project team, or a labor union. The line organization is the vertical structure, and a lateral unit cuts across it. Its unit type has the `unitCategory` `LATERAL_UNIT`. A lateral unit can be a root or sit below any org unit, and lateral units can nest, such as a committee with subcommittees, a labor union with branches, or squads below a tribe. A line unit is never below a lateral unit in the default hierarchy. A lateral unit gives no derived manager. `unitCategory=LATERAL_UNIT` and `unitCategory=ORDINARY_UNIT,LEGAL_ENTITY,ROLLUP_UNIT` on the reads of the tree pick lateral units or line units. |
| Rollup Unit | 集計組織 | An org unit that gathers org units of other trees in a hierarchy other than the default one, such as a region that gathers branches of several divisions. Its unit type has the `unitCategory` `ROLLUP_UNIT`. A rollup unit is not in the default hierarchy, so it has no parent and no child there and is no root there. It can have a parent and children in other hierarchies. See "Rollup units" below. |
| Root | ルート | An org unit with no parent in a hierarchy. A realm can have several roots, for example one for each hospital. `GET /org-units?roots=true` lists them. A rollup unit is no root of the default hierarchy. |

An org unit keeps its identity when its name or its parent changes.
The name and the other details live in dated versions.
The parent lives in dated parent links, one set for each hierarchy.

### Rollup units

A rollup unit exists to gather other units in another hierarchy.
For example, the region "Kanto" gathers the Tokyo branch of one division and the Yokohama branch of another.
Every other org unit is in the default hierarchy.

- A rollup unit is not in the default hierarchy. The reads of the default tree never show it. These are the roots, the children, the subtree below a unit, and the path. Its own subtree and path in the default hierarchy are empty.
- `GET /org-units` still lists it. Its read has the `unitCategory` `ROLLUP_UNIT`. `GET /org-units?unitCategory=ROLLUP_UNIT` lists the rollup units only, and `unitCategory=ORDINARY_UNIT,LEGAL_ENTITY,LATERAL_UNIT` lists the others.
- A unit cannot get a rollup type from a date on which it has a parent or a child in the default hierarchy. A rollup unit cannot get a parent or a child there. Both fail with the status 409, `org_unit.rollup_has_parent` or `org_unit.rollup_has_child`, and the message names the rollup unit.
- A unit that leaves a rollup type for another type is a root of the default hierarchy from that date. From then on, it can get a parent and children there.
- A rollup unit can have a head and members. Managers come from the default hierarchy, so its head gets no derived manager from a unit above. Its head is the derived manager of its other members, as in any unit.
- It takes no work location and no cost center from a unit above. It can have its own, and its members take them.
- A unit type has one `unitCategory`, so a rollup unit is never a lateral unit or a legal entity. A lateral unit sits in the default tree, and a legal entity must be there for the check of secondments.
- A unit type that org units have cannot get or lose `ROLLUP_UNIT` or `LATERAL_UNIT`. Such a write fails with 409 and `ref_item.unit_category_in_use`.

## People

A person has a record of its own. It has names in one or more languages, each with a phonetic name. See [Languages](#languages).
The names can change on a date, and the old names stay for the dates before it. See [People keep their old names](history.md#people-keep-their-old-names).
A person can be linked to a Keycloak user, and does not need one.
So staff who never log in, and people who left long ago, can be stored too.
The free attributes of a person stay in the extension for the same reason. See [Values of people and user attributes of Keycloak](#values-of-people-and-user-attributes-of-keycloak).

A period of service and a qualification belong to a person. The manager of a reporting line is a person.
A write can name the person by the ID of a Keycloak user. The person of that user is then used, and created when the user has none.
Reads, the mask, and the erase work by person. Each has a shortcut by the ID of a Keycloak user.
`GET /people?q=` finds people by a part of the name or the phonetic name of any language, in any case. A person with a Keycloak user is also found by the first name or the last name of the user. The username and the email of the user are not searched, because no read of a person has them. `GET /people?staffNumber=` finds the people with a period of service that has the number. A masked person has no name to find.

| Term | Japanese | Meaning |
|---|---|---|
| Person | 人 | Someone the realm knows. The link to a Keycloak user is optional. One user is linked to at most one person. |
| Employment | 雇用 | A person at an employer, with the staff number that the employer gives. It holds the periods of service of the person there. No request writes it. A new period of service finds it by the staff number, or starts it. |
| Period of service | 在籍期間 | The relationship between a person and an employer, for a period. The employer is a legal entity of the realm, or an external employer. It never changes for one period of service. It also covers people who are not direct employees, such as agency staff (派遣社員) and contractors. Their employer is the agency or the contractor, an external employer. Leaving ends the period of service. |
| External Employer | 外部の雇用主 | An employer outside the realm, such as a staffing agency or a contractor. It is a reference item of the kind `EXTERNAL_EMPLOYER`, not an org unit. |
| Terms of a period of service | 雇用条件 | The conditions of a period of service that change over time. They are the employment type, the grade, the status with its leave reason, the work ratio, and the contract end date. |
| Contract End Date | 契約期間満了日 | The last day of the fixed-term contract in force. An indefinite contract has none. |
| Employment Type | 雇用形態 | The category of the contract, for example full-time, part-time, or temporary. |
| Grade | 等級 | A rank level used for pay or seniority. |
| Status | 状態 | Whether the person is active, on leave, or suspended. |
| Leave Reason | 休職理由 | Why a person is on leave, for example parental leave or sick leave. Only terms with the status "on leave" have one. |
| End Reason | 終了理由 | Why a period of service ended, for example resignation or retirement at the age limit. |
| Assignment | 所属、配属 | The placement of a period of service in an org unit, for a period. |
| Primary Assignment | 主務、本務 | The one assignment marked as the main one. It is optional. |
| Concurrent Assignment | 兼務 | Any further assignment held at the same time. There is no limit on the number. |
| Job Title | 役職 | A managerial or functional title held in an assignment, for example "director" or "head nurse". |
| Occupation | 職種 | The profession or kind of work in an assignment, for example "physician", "nurse", or "clerk". |
| Assignment Kind | 所属区分 | How the assignment is held, for example regular, acting, or support. A kind with the mark `actingHead` makes its heads stand in for an absent head. |
| Work Location | 勤務地 | The site where a person works, for example an office, a plant, a store, a hospital site, or home. It is a reference item of the kind `WORK_LOCATION`. An address, a country, or a time zone can be attributes of the item. |
| Cost Center | コストセンター | The accounting unit that bears the cost of a person. It is a reference item of the kind `COST_CENTER`. The items are a flat list, not a tree. |
| Establishment | 事業場 | The place that labor law counts by, for the worker register, the overtime agreement, and the work rules. It is an attribute of the work location item, not a field. A realm defines it for reference items with `POST /attribute-definitions`. |
| Head | 長 | A flag on an assignment. It marks the person who leads the org unit. |
| Acting Head | 代行、事務取扱 | A head whose assignment kind has the mark `actingHead`. It leads the unit while its assignment holds, in place of the other heads. |
| Reporting Line | レポートライン | A link from an assignment to a manager. It has a kind, solid or dotted, and a period. |
| Unit Role | 組織への役割 | A role that a period of service holds over an org unit without being a member, such as the HR contact of a division or the approver of expenses of a department. The role is a reference item of the kind `UNIT_ROLE`. With `includesDescendants`, it covers the units below too. `GET /org-units/{id}/role-holders?nearest=true` keeps, for each role, only the holders of the nearest unit, the way an approval goes up until it finds an approver. `GET /unit-roles` lists the roles of a date across the realm, for example every safety officer. Its `orgUnitId` keeps the roles over that unit, without the ones that cover it from a unit above. It is data for products. The extension decides no access with it. |
| Qualification | 資格、免許 | A license or certificate that a person holds, with a number and a period. |

A fixed-term contract always has an end date, and an indefinite one has none. So `contractEndDate` of the terms also tells which of the two a contract is.
A renewal is new terms from the first day of the next contract, with a later date. The versions where the date changes give the history of the contracts.
The end of the period of service means that the person leaves. A contract end does not end the period of service, so a renewal that is written late does not drop the person from the units.
`GET /periods-of-service?contractEndFrom=&contractEndTo=` lists the periods of service whose contract ends in that range, by the terms of `asOf` or of today.

### Work location and cost center

The details of an org unit and of an assignment have `workLocation` and `costCenter`.
The values of an org unit are the defaults for its members, and they are dated with the details of the unit.
So a unit that moves to a new site is one change of its details. A person who works elsewhere, such as from home, sets the value on the assignment.

- The value that applies to an assignment is its own value. Without one, it is the value of its org unit on the date. Without that, it is the value of the nearest unit above in the default hierarchy on the date.
- The value that applies to an org unit is its own value, else the value of the nearest unit above.
- The work location and the cost center each follow this rule on their own. A unit can set only a cost center, and take the work location from above.
- The reads of org units and of assignments return the value of the record in `workLocation` and `costCenter`, and the value that applies in `effectiveWorkLocation` and `effectiveCostCenter`.
- A read of an org unit is on a date. A read of an assignment gives each period the values on its date nearest to today. The history of an org unit has the values of the records only.
- A new value of a unit, or a move of a unit, changes the values that apply below it. Each unit and assignment whose read changes gets a new version and a propagated change in the change log. See "Propagated changes" in [keycloak-integration.md](keycloak-integration.md).
- A read of an org unit is the body of `PUT /org-units/{id}`, which changes nothing with the values that apply. The values of a read can differ between the dates of its details, when a unit above changes or the unit moves. So a value that applies on any date of the details that the `PUT` replaces works. Another value fails with 400 and `invalid.value_fixed`.
- The reads of members and of the assignments of a person return the four fields too, on the date of the read. So does the list of assignments across the realm. The token mapper adds the values that apply.
- `GET /org-units/{id}/members` and `GET /assignments` take `workLocation` and `costCenter` with a code. They keep the members whose value that applies on the date is that one. The database applies the filter, so the pages and the count stay right. An unknown code fails with `ref_item.unknown`.
- The values that apply always come from the default hierarchy. A read of members below a unit in another hierarchy filters by them too.
- A move to another org unit does not keep the values of the assignment, because they belong to the old unit. The move can give new ones. A transfer to another employer keeps them.

Job title, occupation, grade, and employment type are four separate things.
One person can be a nurse (occupation), a head nurse (job title), grade 4 (grade), and full-time (employment type).

This project does not use the word "Position" for a job title.
Other systems use "Position" for a seat that exists even when nobody holds it.

## Time

| Term | Japanese | Meaning |
|---|---|---|
| Valid Period | 有効期間 | The dates when a fact is true. It is a half-open range. The start date is included, and the end date is not. No end date means "until further notice". |
| As-of Date | 基準日 | The date for which a read returns the data. The default is today. |
| Effective Date | 発効日 | The date from which a change is true. It can be in the past or in the future. |
| Change Order | 発令、変更指示 | An approved instruction that causes changes on an effective date. It records who approved it. A personnel order and a reorganization are change orders. |
| Change Log | 変更ログ | An append-only record of who changed what and when. |

The valid period says when something was true in the real world.
The change log says when the system learned about it.

### Names of date and time fields

A field with a date or a time is one of two kinds, and its name tells which.

| Name | Kind | Who sets it | Can be in the future |
|---|---|---|---|
| Ends in `At`, such as `recordedAt`, `createdAt`, and `maskedAt` | A time that the system recorded. It is a fact. | The system, when the thing happens | No |
| Ends in `Date`, such as `effectiveDate` and `orderDate`, and `validFrom` and `validTo` | A date of the business. It can be a plan. | The request | Yes |

A date has the form `YYYY-MM-DD`, from `0001-01-01` to `9999-12-31`. Every date of a write, of an import, of a restore, and of a query such as `asOf` must be in that range. Java reads other dates too, but PostgreSQL cannot hold some of them and gives year 0 back as year 1. These are the years that the form writes with no sign, without year 0.

A date of the business does not say whether the thing happened. An end of a period of service next month is a plan today, and the field is the same after that day.
When a reader must know that something happened, the field is an `At` field that an operation sets. No request gives it a value.

## Reference data

Unit types, job titles, occupations, employment types, grades, end reasons, assignment kinds, qualification kinds, leave reasons, unit roles, work locations, cost centers, and external employers are reference data.
Each realm defines its own items.
An item has a code, a name, and optional names in other languages.
The names have valid periods, so a rename that keeps the code shows the old name in a read of an old date. The code and the other values have no dates. See [history.md](history.md).
A field or a query parameter that names an item by its code, such as `grade`, `workLocation`, or `externalEmployer`, takes only the form of a code. A text in another form, such as `a b`, fails with 400 and `invalid.code`, which names the field, before the realm is asked for the item. A code in that form that the realm does not have fails with `ref_item.unknown`, or with the error of the field, such as `org_unit.unit_type_unknown`. The kind of an item, such as the query parameter `kind` of `GET /ref-items`, takes only the form of a code in the same way. A kind in that form that the realm does not have fails with `invalid.kind`, and a path such as `/ref-kinds/{code}` with a code in another form fails with 404 and `ref_kind.not_found`.

These kinds are fixed, because fields of the resources point to them. A realm can add kinds of its own with `POST /ref-kinds`, for example a working time system or a collective agreement. `PUT /ref-kinds/{code}` changes their names. The code never changes, and a `PUT` with another code fails with 400 and `invalid.value_fixed`.

- The items of such a kind are reference items like the others. `/ref-items?kind=<code>` reads and writes them, and the import takes them.
- A free attribute of the type `REF_ITEM` can point to such a kind, so that its value is the code of one of its items.
- An item that a field of a resource names is in use, so `DELETE /ref-items/{id}` fails with 409 and `ref_item.in_use`. Deactivate it instead. An item whose code is the value of a `REF_ITEM` attribute is in use too, as [Free attributes](#free-attributes) says.
- A kind of the realm can be removed when it has no items and no definition of an attribute has it as `refKind`. Otherwise `DELETE /ref-kinds/{code}` fails with 409 and `ref_kind.in_use`. When a definition has the kind, the error names it in `target` and `name`.

## IDs in other systems

Every resource with an ID of its own can have an ID in each system that knows it, such as an HR system, a payroll system, and a time keeping system.
These are org units, people, periods of service, assignments, qualifications, reporting lines, roles over org units, change orders, reference items, kinds of reference data that a realm added, hierarchies, and attribute definitions.
Every ID of every system is one row of one table, also the ID of the system that made the resource.
An org unit, a person, a period of service, an assignment, and a qualification keep `source`, the name of the system that made them. The other resources keep no system.

- A write with `source` and `externalId` stores the ID of that system for the resource. It replaces the ID that the system had. A write without them leaves the IDs as they are.
- A create also sets `source` of the resource. It never changes, also when the ID of that system is removed. A `PUT` with no `externalId` can give the `source` that a read has. Another `source` then fails with 400 and `invalid.value_fixed`.
- The other resources keep no system, so `source` names only the system of `externalId`. The `PUT` of a reference item, a kind of reference data, a hierarchy, an attribute definition, or a change order stores the ID as above. A reporting line and a role over an org unit take `source` and `externalId` only in a create. A create or a `PUT` with `source` and no `externalId` fails with 400 and `invalid.value_fixed`. One with `externalId` and no `source` fails with 400 and `invalid.required`. `PUT /external-ids` changes the IDs of every resource.
- A read gives `externalIds`, so a write can give it too. A `PUT` with another list fails with 400 and `invalid.value_fixed`, as with the other fields that only a response fills.
- A read of a resource gives `externalIds`, the list of every ID, and `source` when the resource keeps it. The ID of the system of `source` comes first, then the others by system. A resource with no ID has no `externalIds`. A read of many resources reads the IDs of all of them at once.
- An ID is part of its resource. A change of an ID counts up the version of the resource, once in a write.
- `PUT /external-ids` stores the ID of one system for one resource, and `DELETE /external-ids` removes it.
- A client writes only for the systems that the realm lists for it. So the payroll sync cannot give, change, or remove an ID of the HR system. [The systems that a client may write for](keycloak-integration.md#the-systems-that-a-client-may-write-for) says how.
- A resource has at most one ID for each system.
- One ID of one system names one resource of a kind.
- An ID finds only the same text. So an ID has no hidden character and is in the Unicode form NFC. Another ID fails with `invalid.hidden_character` or `invalid.not_nfc`. See [import.md](import.md).
- `GET /external-ids/lookup?resourceType=&source=&externalId=` finds the resource.
- `GET /external-ids?resourceType=&resourceId=` lists every ID of one resource, the ID of the system that made it first. That one has `own`.
- The import matches a row by the ID of any system. A file of the payroll system finds a person that the HR system made, when the person has an ID of the payroll system.
- A resource that goes away takes its IDs with it. A transfer to another employer is the one exception. It removes each assignment, reporting line, and role over an org unit that starts on its date or later, and gives their IDs to their copies. A mask and an erase remove the IDs of the person and of the records of the person. These records are the periods of service, the assignments, the qualifications, the roles over org units, and the reporting lines where the person reports or is the manager. No person takes a removed ID of the person again until it is allowed, as [personal-data.md](personal-data.md) explains.
- The IDs of an org unit, a reference item, a kind of reference data, a hierarchy, and an attribute definition need the permission to read the org structure. The others need the full read.

## Free attributes

Org units, people, the terms of periods of service, assignments, qualifications, and reference items have `attributes`, a JSON object for values that the realm needs.
A realm defines each name with `POST /attribute-definitions` before a write gives it, so that products use one name for one thing.

- The attributes of one write are at most 64 KB as JSON, counted in bytes of UTF-8. A larger write fails with `attribute.too_large`.
- A definition is for one kind of resource and one name. It has a type, `STRING`, `NUMBER`, `BOOLEAN`, `DATE`, or `REF_ITEM` with a kind of reference data. A `DATE` value is a text in the form `YYYY-MM-DD`, in the range of every other date.
- A `NUMBER` value must be a number that a 64-bit floating point number (IEEE 754 double) gives back as the same number. JavaScript reads every JSON number as such a number, and so do most other clients and spreadsheets. Such a number has at most 17 significant digits and is at most 1.7976931348623157e308 in size. Every number with at most 15 significant digits from 1e-307 to 1e308 in size fits, and so do 0 and every whole number from -9007199254740992 to 9007199254740992. Another number fails with `attribute.bad_value`, such as `1e400`, `1e-400`, `50.000000000000001`, or `9007199254740993`. A double would read them as infinity, 0, 50, and 9007199254740992. A number that fits is stored as sent, and a read gives back the same number. This holds for a REST write, a JSON import, and a CSV import, where such a cell fails with `csv.bad_number`. A restore takes only such numbers too, because a write stores no other.
- A definition with `multiple` holds a list. The value is a JSON array, and each element has the type. A `REF_ITEM` list checks the code of each element.
- A reference item is in use while a `REF_ITEM` value for its kind has its code, alone or in a list. Every row and every version counts, also past and future ones. `DELETE /ref-items/{id}` then fails with 409 and `ref_item.in_use`, and the error names the attribute in `target` and `name`. A value of the item itself does not count, because it goes with the item. An item of another kind with the same code does not count either.
- A text that is empty or only spaces fails with `invalid.blank`, also an element of a list, as a CSV cell cannot hold such a text. An empty array fails with `invalid.blank` too. The error names the field, for example `attributes.shifts`. Leave the name out, or give null, for no value.
- A text of the type `STRING` that starts or ends with white space fails with `invalid.surrounding_space`, also an element of a list and a `fillValue`. White space is what `String.strip()` of Java removes, so a tab, a line break, and the full-width space count, and a no-break space does not. The error names the field, for example `attributes.shifts`. A write stores a text as it is sent, so a read gives back the same text. A space or a line break inside a text is kept.
- A name with null has no value. Every write stores the attributes without it, as an import does. So `"attributes": {"note": null}` and `"attributes": {}` store the same row. A required name with null fails with `attribute.required`.
- A text with NUL (U+0000) or with half of a surrogate pair fails with `invalid.character`, as in every other field, because the database cannot store it as sent. This holds for the name of a definition and for a key in `attributes` too. The error names the field and the code point.
- The name of a definition with a hidden character, such as a line break or a zero-width space, fails with `invalid.hidden_character`. A value keeps such characters.
- A text is stored as it is sent, so a value can hold HTML, and so can a name. The API answers with JSON and escapes nothing for a web page. An application that shows a value or a name escapes it.
- Every write of the resource is checked against the definitions. A value of the wrong type fails with `attribute.bad_value`. A missing required one fails with `attribute.required`.
- A name with no definition fails with `attribute.unknown`, also with null. This holds for a REST write and for a JSON import, also for a row that changes nothing else. A CSV file has a column for each name, and a column of a name with no definition fails the file with `csv.bad_column`.
- An object has no type. Split it into several names, such as `addressZip` and `addressCity`.
- The target, the name, the type, `refKind`, and `multiple` of a definition never change. A `PUT` with another value fails with `invalid.value_fixed`. To change the type, create a definition with another name, set its values through an import, and delete the old one with `clearValues=true`.
- A required attribute has a value in every row of the resource. A resource with dates, such as an org unit, the terms of a period of service, or an assignment, has a row for each version, the past ones too. A create with `required` true, or a change from false to true, needs `fillValue` when a row has no value, and puts it into each such row. A row with a value keeps it. Without `fillValue`, the write fails with `attribute.fill_value_required` and the number of rows with no value. `fillValue` must fit the type, `multiple`, and `refKind`, and goes only with `required` true. Only that write uses it, so a later write that leaves the attribute out fails with `attribute.required`.
- A delete fails with 409 and `attribute.in_use` while a row has a value of the name. A row with null for the name has no value. `DELETE /attribute-definitions/{id}?clearValues=true` removes the name from each row with a value first.
- A fill or a clear holds the realm alone, as an import does, and writes every row or none. The version of each resource whose rows it changes counts up once, and the resource gets an entry in the change log. So the stored values always meet the definitions, and a read is always a body of a write. An import of definitions follows the same rules.
- A reader of the org structure may read the definitions.
- The values are JSON text in the database. No read searches inside them. A value that a read must filter by needs a field of its own.

### Values of people and user attributes of Keycloak

The values of a person stay in the extension, so that people without a Keycloak user have them too.
User attributes of Keycloak are for what login and tokens need.

| | User attributes of Keycloak | Attributes of a person |
|---|---|---|
| Names | One set for the realm, shared with other extensions, LDAP, and identity providers | The extension only |
| Declared in | The user profile. Keycloak ignores the others by default | `/attribute-definitions` |
| Values | Lists of text | JSON, with types and lists |
| People without a user | Have none | Have them |

## Languages

Names can have text in several languages, for example Japanese and English.
An org unit and a person also have a phonetic name (よみがな) for sorting.
It is not a translation.

An org unit keeps its names for each language, with a name, a short name, and a phonetic name.
A language is a BCP 47 tag, such as `ja`, `en`, or `zh-Hant`.
One language of each version is the primary one.

```json
{
  "name": "Sales Division",
  "shortName": "Sales",
  "primaryLanguage": "ja",
  "names": {
    "ja": {"name": "営業部", "shortName": "営業", "phoneticName": "えいぎょうぶ"},
    "en": {"name": "Sales Division", "shortName": "Sales"}
  }
}
```

- A write sends `primaryLanguage` and `names`. `primaryLanguage` must be a key of `names`. So `"primaryLanguage": "en"` with only the key `ja` fails with 400 and `invalid.primary_language`.
- A tag must be well-formed by BCP 47 (RFC 5646) and in the form that `java.util.Locale.toLanguageTag()` gives back. That form has the language in lower case, the script in title case, and the region in upper case, such as `ja`, `en-US`, and `zh-Hant-TW`. It also replaces an old tag with the current one, such as `he` for `iw`, `id` for `in`, and `tlh` for `i-klingon`. So `JA`, `en-us`, `zh-hant`, and `iw` fail with 400 and `invalid.language_tag`, which names the field and the tag. A write never changes a tag, so a read gives each tag as the write sent it. This holds for a REST write, an import, and a restore. A restore fails with 400 and `restore.bad_value`, which names the `list`, the `id` of the row, the field, and `invalid.language_tag` in `rule`.
- `en_US`, an empty tag, and `und` fail in the same way. No registry is checked, so `xx` is stored.
- As every tag has one form, two keys of `names` never name one language.
- A read gives `name`, `shortName`, and `phoneticName` in the language of the reader, and every language in `names`.
- The names of a reader come from the key of the language of the reader. Else they come from the key that is the language of that tag alone, such as `en` for `en-GB`, else from the primary language.
- A read of the API takes the tag of `Accept-Language` with the highest `q`, the first one on a tie, and skips `*`. It reads the tag as Java does, so `en-us` reads the names of `en-US`, and `iw` reads the names of `he`. A tag with `q=0`, `q=0.0`, `q=0.00`, or `q=0.000` is not acceptable, as RFC 9110 says, so it is never used. So `ja;q=0, en` gives the names of `en`. With no `Accept-Language`, or when every tag has `q=0`, it gives the primary names.
- Every request of the API first checks `Accept-Language` by RFC 9110 and RFC 4647. Each element of the list is a basic language range, such as `ja` or `en-US`, or `*`, with at most a `q` from 0 to 1 that has at most three digits after the point. A header in another form fails with 400 and `invalid.header`, which names `Accept-Language` in `field` and the bad element in `value`. Nothing is read or written. So `ja;q=2`, `ja;q=.5`, `ja;q=0.5555`, `en_US`, and `ja;level=1` fail. `Q=0.5` is the same as `q=0.5`, and spaces can go around `;` and `,`. An empty element, as in `ja, , en`, is ignored, as RFC 9110 asks. The message of this error is in English.
- The message of any other error is in the language of the same tag, else in English. So `ja;q=0` and `fr, ja;q=0.5` get English. See [Errors](keycloak-integration.md#errors).
- Other reads that name a unit, such as the path of a member or a list of role holders, give the name in the language of the request too.
- A token gives the names in the language that the user picked, else in the default language of the realm. A realm with no languages turned on gives English. The tag of that language matches a key in the same way.
- The match of the attribute sync uses the primary name.
- Lists sort siblings by the primary phonetic name and the primary name, whatever the language of the reader.
- A search matches the name, the short name, or the phonetic name of any language.
- A change of the default language of the realm changes no name. A unit can have its own primary language.

A person keeps its names the same way, with a name and a phonetic name for each language.
A person has no short name.

```json
{
  "name": "Taro Yamada",
  "nameSource": "RECORD",
  "primaryLanguage": "ja",
  "names": {
    "ja": {"name": "山田 太郎", "phoneticName": "やまだ たろう"},
    "en": {"name": "Taro Yamada"}
  }
}
```

- A write and a read of a person work as for an org unit, with `name` and `phoneticName` in the language of the reader.
- A person with a linked Keycloak user can have no names. A response then has the name of the user in `name`, and an empty `names`. A person with no linked user needs names.
- A search matches the name or the phonetic name of any language, in the names of its date. It also matches the user of a person, as [People](#people) says.
- Each period of the names of a person has its own languages and its own primary language. A read has the names of its date, with `validFrom` and `validTo`.
- A mask and an erase remove the names of every language and of every period.

A reference item keeps its names the same way, with only a name for each language.
Each period of the names of an item has its own languages and its own primary language. See [Reference items keep their old names](history.md#reference-items-keep-their-old-names).

```json
{
  "code": "manager",
  "name": "Manager",
  "primaryLanguage": "ja",
  "names": {
    "ja": {"name": "部長"},
    "en": {"name": "Manager"}
  }
}
```

- A write and a read of an item work as for an org unit, with `name` in the language of the reader.
- Other reads that name an item, such as `roleName` in the three lists of roles over org units, give the name in the language of the request too.
- A token has the codes of items, not their names.
- The attribute sync matches a job title by its code or by its primary name.

A kind of reference data that a realm added keeps its names the same way, with only a name for each language.

```json
{
  "code": "work-location",
  "name": "Work location",
  "primaryLanguage": "ja",
  "names": {
    "ja": {"name": "勤務地"},
    "en": {"name": "Work location"}
  }
}
```

- A write and a read of a kind work as for an org unit, with `name` in the language of the reader.
- A fixed kind such as `UNIT_TYPE` has no names.

## Examples

### A small clinic

- One root org unit for the clinic.
- Each staff member has one period of service and one assignment to the root.
- Job titles and grades are not used.

### A corporation with several hospitals

- One root org unit for each hospital.
- Each hospital has departments and wards below it. Its committees are lateral units below the hospital.
- A physician has a primary assignment in one hospital and a concurrent assignment in another.
- The terms of the period of service of a part-time nurse have a part-time employment type and a work ratio.
- A nurse on parental leave has the status "on leave" and the leave reason "parental leave". The assignment stays.
- A nurse who accepted an offer has a period of service that starts on the first day. Reads before that date do not show the nurse as a member.
- A reorganization on April 1 is one change order that renames and moves many units on that date.

### A general company

- One root for the company, with divisions, departments, and sections below it.
- Each employee has a grade.
- A second hierarchy puts the same org units in another tree, such as regions that gather branches of several divisions. `POST /hierarchies` creates it, and `PUT /org-units/{id}/parent?hierarchy=` gives a unit a parent in it.
- A region is a rollup unit. It is in the second hierarchy only, and the default tree does not show it.
- A person is in an org unit, not in a hierarchy. So the members of a unit show in every tree that has the unit.
- A project team is a lateral unit. Its members hold concurrent assignments, and keep their managers in the line organization.
- A dotted reporting line links a member to a project manager.

## Employers

Every period of service names its employer. The employer is an org unit that is a legal entity on the first date of the period of service, or an external employer.

- An org unit is a legal entity when its unit type has the `unitCategory` `LEGAL_ENTITY`. Set it once on the types such as "company" and "medical corporation".
- A realm needs at least one legal entity before its first period of service.
- A request can leave the employer out when the realm has exactly one legal entity on that date. With several, the request must name it. Nothing is guessed from the org unit where the person works.
- The employer of a period of service never changes. A move to another employer is the end of one period of service and the start of another.
- `POST /periods-of-service/{id}/transfer` does that move in one write. The new period of service gets the terms, the assignments, the reporting lines, and the roles over org units of the old one from the date on, and names the old one in `continuesPeriodOfServiceId`. So the years of service can be counted across the two. The new period of service keeps the end of the old one. The new employer must exist until that end, or the transfer fails with `period_of_service.employer_ends` and writes nothing. The new terms keep their contract end. A contract in the terms of the date that ends before the date fails with `period_of_service.contract_end_before_terms`.
- An assignment, a reporting line, or a role over an org unit that starts on the date of the transfer or later goes away from the old period of service. Its copy takes its IDs of other systems, so a system that knows it by such an ID still finds it. One that holds before the date only ends and keeps its IDs. Its copy gets none.
- `POST /periods-of-service/transfers` does it for every person of one employer, for a merger of two legal entities. A person who also works at the new employer on the date makes it fail with `period_of_service.overlap`, and it moves nobody. It can end the old employer in the same write. Both employers are legal entities on the date. A request that moves nobody gets the same checks, so a bad value fails and writes nothing. With good values and `endEmployer`, it still ends the old employer.
- The copy of an assignment starts on the end of the old one, so its `endedOnStart` lists the old one. A merger that moves several periods of service of one person keeps the dates between their assignments, so the copies end and start on the same dates as the old ones.
- A legal entity stays one while periods of service name it. Its unit type stays `LEGAL_ENTITY`, the unit does not get a type of another category from a date on which a period of service starts, and the unit does not end before the periods of service do.
- A staff number is unique for one employer. Two employers can give the same number to two people. The database has a unique index on the employer and the number.
- A person has at most one period of service at one employer on a date, also with two staff numbers. A second role at the employer is an assignment of the same period of service. A new period of service, a later end, a removal of an end, and a transfer that would share a date with another period of service of the person at the employer fail with 409 and `period_of_service.overlap`. The error names the other period of service in `id`. A person may hold periods of service at two employers at once.
- A staff number names one employment at an employer. A new period of service with the number of an employment of its person joins that employment. A new number starts another employment of the person, and the old one keeps the old number. A period of service with no number starts an employment of its own.
- `GET /employments` lists the employments, each with its periods of service. It finds them by staff number, employer, external employer, and person. `GET /employments/{id}` reads one. An employment goes away with its last period of service.
- The change log has no entry of its own for an employment. An employment changes only with its periods of service, and each such write has an entry for the period of service.
- A person who is employed by one legal entity and works in an org unit of another is seconded. The period of service names the first, and the assignment names the org unit.
- Each org unit belongs to one legal entity on a date, or to none. A legal entity belongs to itself. Any other unit belongs to the nearest legal entity above it in the default hierarchy. The unit types of the date decide which units are legal entities.
- A legal entity can sit below another one, such as a company below its holding company. A branch of the company belongs to the company, not to the holding company.
- A unit with no legal entity above it in the default hierarchy belongs to none. Such units are a rollup unit, a lateral root such as a labor union, and a unit above every legal entity.
- The reads of members and of the assignments of a person have `employerId` and `seconded`. An assignment is a secondment when the employer of the period of service is a legal entity and the org unit belongs to another legal entity on the date. A unit that belongs to no legal entity gives no secondment, and neither does an external employer.
- `GET /org-units/{id}/members` and `GET /assignments` take `seconded=true` for only the seconded people, and `seconded=false` for everyone else. The database applies the filter, so the pages stay right.

For example, with a holding company H above company A, and company B beside them:

| Employer | Org unit | Seconded |
|---|---|---|
| A | A rollup unit "Kanto" | No |
| A | A labor union at the root | No |
| A | A branch of B | Yes |
| H | A branch of A | Yes |
| A | A branch of A | No |
| A staffing agency | A branch of B | No |

### External employers

A dispatched worker (派遣社員) or a contractor is employed by an agency outside the realm. The agency is an external employer. It is a reference item of the kind `EXTERNAL_EMPLOYER`, with a code, names by language, attributes, IDs of other systems, and `active`, like other reference items. It is not an org unit, so it is not in any tree.

- A period of service names it by its code in `externalEmployer`, in place of `employerId`. A request with both fails with `period_of_service.employer_twice`. A request with neither works as before.
- A new period of service needs an active item. An unknown code fails with `period_of_service.external_employer_unknown`, and an inactive item with `period_of_service.external_employer_inactive`. A stored period of service keeps an item that is no longer active.
- An external employer is no legal entity. A realm with exactly one legal entity still lets a request leave the employer out.
- The external employer of a period of service never changes. `POST /periods-of-service/{id}/transfer` rejects a period of service with an external employer with `period_of_service.transfer_external`. `POST /periods-of-service/transfers` moves the people of a legal entity only. A move from an agency to direct employment ends one period of service and starts another.
- A staff number is unique for one external employer, as for one legal entity.
- A period of service with an external employer is never a secondment. The reads of a period of service, of members, and of the assignments of a person have `externalEmployer` and no `employerId`.
- `GET /periods-of-service?externalEmployer=` lists the periods of service of one external employer. It can name an item that is no longer active.
- An item that a period of service names is in use, so it cannot be deleted. Deactivate it instead.
- The sync from user attributes names the employer by the code of an org unit, so its new periods of service have a legal entity.

## Out of scope

- Which end user of an application may see which person. The application that calls the API decides that. The extension checks the caller itself. These are its role, the systems that its client may write for, the org units that its client may read and write, how far ahead it may read the structure, and the permission of Keycloak for a write that also changes data of Keycloak. See "Admin REST API" in [keycloak-integration.md](keycloak-integration.md).
- Seats and headcount control. A vacant head post is a unit with no head. A number of posts can go into the attributes of the org unit.
- Shift plans and daily duty rosters.
- People who work for legal entities in different realms. Legal entities in one realm are in scope.
