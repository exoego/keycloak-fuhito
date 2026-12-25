# Keycloak integration

This document explains how the extension plugs into Keycloak.
The integration tests check the tables, the entities, and the admin REST API against Keycloak 26.8.
The notes on `kc.sh` come from the Keycloak documentation.

## What an operator must know

Read these points before the extension holds data of real people.

- **The data of people is stored as clear text.** Names, phonetic names, staff numbers, the numbers of qualifications, and free attributes are plain values in the tables of the extension. The extension encrypts nothing. So encrypt the disks and the backups of the database, and limit who can read its tables. See "What is stored about a person" in [personal-data.md](personal-data.md).
- **The removal of a user in Keycloak does not erase the person.** The record stays, with the names and the attributes that it has. Only `DELETE /people/{id}/data` and `DELETE /users/{userId}/data` erase it. See "Three ways" in [personal-data.md](personal-data.md).
- **Every administrator gets every role of the extension.** Each holder of `realm-admin`, and each holder of the role `admin` of the master realm, can read, write, restore, and erase from the first start on. There is no way to opt out. The extension adds its roles to these two again at each start. So an administrator who must not see the data of people needs single admin roles of Keycloak in place of `realm-admin`. Some of these also lead to the roles of the extension, see [Roles](#roles).
- **Keep `/admin` away from the internet.** The endpoints are under `/admin/realms/{realm}/fuhito`. Users need `/realms` and `/resources` to log in, and not `/admin`. Block the path at the reverse proxy. The option `hostname-admin` of Keycloak does not block it. See "Configuring a reverse proxy" in the guides of Keycloak.
- **Send a token with a role of the extension only to Keycloak.** A product that gets the token of a service account from another product could call the API with it until the token ends. Keycloak looks at the roles of the service account and of its client, and not at who sends the token. So use one client for the calls to the extension, and another one for the calls to other products. Give a role of the extension only to the first one.
- **An update of the realm removes the realm attributes that it leaves out.** `PUT /admin/realms/{realm}` with `attributes` keeps only the attributes of the extension that the request has. A request with only one of them removes `fuhito.timeZone` and each `fuhito.sources.{clientId}`. Every endpoint then answers 409, see [What today is](#what-today-is). So send every attribute. `kcadm.sh update realms/{realm} -s` with one attribute keeps the others.
- **Keep the user cache of Keycloak on.** Without it, many changes of the names of users at once can use up the connections of the server. See [A change of the name in Keycloak](#a-change-of-the-name-in-keycloak).
- **An event listener of your own must wait for the commit.** A dry run of the sync from user attributes makes the admin events of its writes, and then rolls back. Keycloak stores and logs none of them. A listener that sends an event on at once would send them, against the contract of `EventListenerProvider`.

## Unsupported Keycloak APIs

The extension uses these Keycloak APIs that Keycloak does not promise to keep stable.

| API | Use |
|---|---|
| `JpaEntityProvider` | Own tables in the Keycloak database |
| `AdminRealmResourceProvider` | Own endpoints in the admin REST API |
| `AdminPermissionEvaluator` | Permission checks for the caller |
| `AbstractOIDCProtocolMapper` | The protocol mapper for tokens |
| `TimerProvider`, `ClusterAwareScheduledTaskRunner`, and `ExecutorsProvider` | The timer that cleans up the change log |
| `ObjectMapperResolver` and a JAX-RS `MessageBodyReader` | The JSON bodies of the own endpoints, read with the settings of Keycloak |
| A JAX-RS `ContainerRequestFilter` with `ResourceInfo` | The check of the query parameters of the own endpoints |
| A global `EventListenerProvider` | The events of a change of a user, for the name of a person |

All code that touches these APIs is in the package `net.exoego.keycloak.fuhito.keycloak`.
When Keycloak changes one of them, only that package needs a change.

## Tables

- Every table name starts with `FUHITO_`.
- No table has a foreign key to a Keycloak table. Rows store Keycloak IDs as plain values.
- A period of service stores the ID of a Keycloak user. The API checks that the user exists in the realm.
- Liquibase creates and updates the tables when Keycloak starts.
- The changelog is `META-INF/fuhito/changelog.xml` in the jar.

## Overlap rules in PostgreSQL

The application checks that periods do not overlap.
On PostgreSQL the database checks it again with exclusion constraints.

- One org unit has no two sets of details on the same date.
- One org unit has no two parents on the same date in one hierarchy.
- One period of service has no two sets of terms on the same date.
- One assignment has no two sets of details on the same date.
- One period of service has no two primary assignments on the same date.
- No two org units have the same code on the same date.
- One period of service has no two equal roles over one org unit on the same date.
- One reference item has no two sets of names on the same date.

The constraints need the `btree_gist` extension, and the extension creates it when Keycloak starts.
On PostgreSQL 13 or later, the owner of the database may create it.

When the database user may not create the extension, Keycloak does not start.
The log has an error from Liquibase that says `permission denied to create extension "btree_gist"`.
An administrator then runs `CREATE EXTENSION btree_gist` in the database, and starts Keycloak again.

Other databases have only the checks of the application.

## Assignments in tokens

The protocol mapper "Org assignments" adds the assignments of the user that hold today to tokens.
Its provider ID is `fuhito-assignments-mapper`.
Add it to a client or to a client scope, the same as any other mapper.

- The claim name can be set on the mapper. The default is `assignments`.
- The mapper can add the claim to the access token, the ID token, and the user info response.
- The primary assignment comes first.
- A user with two periods of service at the same time, at two employers, can have a primary assignment in each. Then the one of the period of service that started first comes first. The same order holds for `GET /users/{userId}/assignments`.
- A user with no assignment gets an empty list.
- When the read of the assignments fails, for example for an error of the database, the token has no claim and the login goes on. The log has a line at ERROR with the ID of the user.
- The claim has a limit in the access token and the ID token. See "The size of the claim" below.
- A missing claim means that the assignments are not known. It does not mean that the user has none.
- The read runs in a transaction of its own, so it takes its own connection of the pool while it runs.
- Each assignment is judged on the date of its own org unit. That is the date of the realm unless a unit sets its own time zone. See "What today is" below.

The setting "Fields of the claim" of the mapper lists the fields that each entry has. Its key is `fuhito.claim.fields`.

- An entry has only the listed fields. A field that a later version of the extension adds is not in the claim until the list names it.
- `orgUnitId` is required. Names of units can be the same and can change, so an application tells units apart by the ID.
- In the admin REST API of Keycloak, `##` separates the fields.
- Keycloak refuses a mapper with no list, with a list that has no `orgUnitId`, or with an unknown field.
- Keycloak does not check the list when a client or a realm is created together with its mappers. With such a list, the tokens have no claim and the log has a line at ERROR.

A product that needs only the org unit can take this list.

```text
orgUnitId##orgUnitName##orgUnitPath
```

This list has every field.

```text
assignmentId##orgUnitId##orgUnitName##orgUnitPath##orgUnitCode##unitType##unitCategory##jobTitle##occupation##kind##effectiveWorkLocation##effectiveCostCenter##organization##head##primary##staffNumber##status
```

These are the fields. A listed field with no value is left out of the entry.

| Field | Meaning |
|---|---|
| `assignmentId` | The ID of the assignment |
| `orgUnitId`, `orgUnitName`, `orgUnitCode` | The org unit |
| `orgUnitPath` | The units from the root down to the org unit, each with `id` and `name` |
| `unitType` | The code of the unit type of the org unit |
| `unitCategory` | The category of the org unit, which is `ORDINARY_UNIT`, `LEGAL_ENTITY`, `LATERAL_UNIT`, or `ROLLUP_UNIT`. A committee is a `LATERAL_UNIT`, for example |
| `jobTitle`, `occupation`, `kind` | The codes of the reference items |
| `effectiveWorkLocation`, `effectiveCostCenter` | The codes of the work location and the cost center that apply today. They are the ones of the assignment, else of its org unit, else of the nearest unit above in the default hierarchy |
| `organization` | The alias of the Keycloak organization that the org unit belongs to today. It is the one that the unit links, else the one that the nearest unit above in the default hierarchy links. Left out when no such unit links one, or when the realm has Organizations turned off |
| `head`, `primary` | The flags of the assignment |
| `staffNumber` | The staff number of the period of service |
| `status` | The employment status today |

The alias in `organization` is the key that Keycloak gives an organization in its own claim `organization`. That claim tells the organization that the user logged in to. So an application can keep only the assignments of that organization, from the token alone. Keycloak never changes the alias of an organization.

The names of units are in the language of the user. That is the language that the user picked, else the default language of the realm. A realm with no languages turned on gives English. A unit with no name in that language gives its primary name.

Every client that gets the token can read the claim. So list only the fields that the client needs, above all for `staffNumber` and `status`.
The status tells, for example, that a person is on leave. The leave reason is never in the claim.

Some admin roles of Keycloak read the claim without `fuhito-view-people`, also the staff number and the status.

- A holder of `manage-clients` reads the claim of every user who logs in to a client of the holder.
    - The holder can add a client scope that has the mapper to any client. The claim then follows the settings of that mapper.
    - Before Keycloak 26.8.2, the holder can also add the mapper itself to any client, with every field.
    - From Keycloak 26.8.2, only a holder of `manage-realm` adds, changes, or removes a mapper. The realm attribute `allowedProtocolMapperTypesForClientAdministrators` names the mappers that a holder of `manage-clients` may use too. Leave `fuhito-assignments-mapper` and `fuhito-unit-roles-mapper` out of it.
- A holder of both `view-clients` and `view-users` reads the claim of any user, and the user need not log in. Keycloak makes an example token of any user for a client that has the mapper.
- So give these roles only to someone who may read the assignments, the staff number, and the status of every user.

### Limit the claim to some org units

A realm can hold several sites, and a person can work at two of them. The setting "Limit to org units" gives a client only the assignments of its own site. Its key is `fuhito.limit.orgUnitIds`.

- The setting takes the IDs of org units. In the admin REST API of Keycloak, `##` separates them.
- The claim has the assignments in these units and in the units below them in the default hierarchy. With no ID, it has all assignments.
- The units below are the ones of today, on the same date as the assignments.
- `orgUnitPath` still starts at the root. So the client sees the IDs and the names of the units above a named unit. It needs them to tell whether a role over such a unit covers the org unit.
- Keycloak refuses a mapper with an ID that the realm does not have. When a named unit is removed later, it adds no assignment, the other named units still do, and the login goes on. The log then has a line at WARN with the ID.
- Keycloak does not check the setting when a client or a realm is created together with its mappers. With a text that is not a list of IDs, the tokens have no claim and the log has a line at ERROR.
- The setting limits only this claim. The mapper "Org unit roles" still adds every role of the user.

Add the mapper only to clients that need it.
The claim is as old as the token. An application that needs the state of this minute should call the API.

The mapper does not need Keycloak Organizations.

### The size of the claim

The claim grows with the number of assignments, the depth of the tree, and the length of the names.
An application sends the access token in a header, and many servers refuse a header of more than about 8 KiB.
So the setting "Maximum size of the claim" of the mapper limits the claim. Its key is `fuhito.max.bytes`.

- It counts the bytes of the value of the claim as JSON in UTF-8. The default is 4096, and a value is a whole number from 1 to 999999999.
- A larger claim is left out of the access token and the ID token as a whole. It is never cut, because a part of the list looks like the whole list.
- The log then has a line at WARN with the ID of the user, the size, and the limit.
- The user info response has no limit, because it is a body and not a header. An application that finds no claim in a token reads the user info with that token. It gets the assignments of the user who logged in, and needs no role of the extension. The setting "Add to userinfo" must be on for that.
- Keycloak checks the setting when a mapper is added or changed. It does not check it when a client or a realm is created together with its mappers. With a wrong value, the tokens have no claim and the log has a line at ERROR.

With the default, the claim holds this many assignments. The list of fields decides the size of an entry, so the table has the list with every field and the list of a product that needs only the org unit.

| Fields of the claim | Depth of the org unit | Assignments | Length of the access token |
|---|---|---|---|
| Every field | 4 | 5 | 6,210 |
| Every field | 8 | 4 | 6,799 |
| `orgUnitId`, `orgUnitName`, `orgUnitPath` | 4 | 11 | 6,806 |
| `orgUnitId`, `orgUnitName`, `orgUnitPath` | 8 | 6 | 6,681 |

- Each assignment has a job title, an occupation, and a kind. Its org unit has a code and a unit type, and a work location, a cost center, and a Keycloak organization apply to it.
- The names of the units are Japanese and have three to six letters.
- `ClaimSizeIT` measures the table, and fails when the document says another number.

The token without the claim has about 1,400 characters, and each realm role of the user with a name of 20 letters adds about 31.
These servers take a token of this many characters with their default settings.

| Server | Longest token |
|---|---|
| Tomcat 11.0 | 8,100 |
| nginx 1.30 | 8,168 |
| Apache httpd 2.4 | 8,169 |
| Node.js 24 | 16,320 |

## Roles over org units in tokens

The protocol mapper "Org unit roles" adds the roles over org units of the user that hold today to tokens. An example is the HR contact of a division.
Its provider ID is `fuhito-unit-roles-mapper`. It is a mapper of its own, so a client can get the roles without the assignments, or the assignments without the roles.

- The claim name can be set on the mapper. The default is `unitRoles`.
- The roles come in the order of their start. A user with no role gets an empty list.
- Today is the date of the realm, as for `GET /users/{userId}/unit-roles`.
- The rest is as for the mapper "Org assignments". See "Assignments in tokens" above. This holds for the language of the names, the tokens that get the claim, a read that fails, who can read the claim, and the size of the claim.

| Field | Meaning |
|---|---|
| `role` | The code of the role |
| `orgUnitId`, `orgUnitName` | The org unit that the role names |
| `includesDescendants` | True when the role covers the units below too |

The claim does not list the units below that a role covers. A list of about 100 units would pass the default limit, so the claim would go away for the people with the widest roles. To tell whether a role with `includesDescendants` covers a unit, look for its `orgUnitId` in the path of the unit. `GET /org-units/{id}/path` gives the path.

Each mapper has a limit of its own. A client with both mappers can get a token of about 12,300 characters when both claims are near the default limit of 4,096 bytes. Most servers refuse that. Lower the limits when such users exist.

## Keycloak Organizations

The extension does not need Keycloak Organizations. A realm with Organizations turned off works.

An org unit can be linked to a Keycloak organization.
The link says that the unit, for example a hospital, stands for that organization.

- `PUT /org-units/{id}/organization` with `{"version": 3, "organizationId": "..."}` sets the link.
- `DELETE /org-units/{id}/organization?version=3` removes it.
- One organization is linked to at most one org unit.
- When the organization is removed in Keycloak, the link is removed too. The org unit stays. Its version counts up, and the change log gets a propagated change of it with the cause `KEYCLOAK_ORGANIZATION_REMOVED`. See "Change log" below.

The Organizations API of Keycloak changes between minor versions.
Only the class `KeycloakOrganizations` calls it.

The link is data of the extension. The extension reads an organization to check that it exists and to learn its alias.
It never changes an organization, its groups, or its members. An assignment does not make a user a member of an organization.
An application that needs both keeps the members of an organization itself, through the admin API of Keycloak.

## Removal of a realm or a user

When a realm is removed, the extension deletes every row of that realm in the same transaction.
The removal waits for the writes of the realm that run, and deletes what they wrote too.
A write of the realm that comes during the removal waits for it. It then fails with 404 and `realm.not_found`, and writes nothing.
The cleanup of the change log takes the row of the realm before the entries, as the removal does. So the two wait for each other in turn. A cleanup that waited for the removal skips the realm.

When a user is removed from Keycloak, the extension keeps the history of that person.
In the same transaction it ends only what would still hold.

- A period of service that is open on that day ends on that day, with its terms, its assignments, its roles over org units, and the reporting lines of its assignments. Those that would start on that day or later are removed.
- A period of service that would start on that day or later is removed, because it never held.
- A reporting line where the user is the manager ends on that day.
- Qualifications stay as they are.
- A person with no names in the record loses the name that its read took from the user. It gets a new version and a propagated change with the cause `KEYCLOAK_USER_REMOVED`. A user with no name changes no read, so its person gets none.
- The change log keeps every entry. Each record that the removal ended gets one more entry `UPDATE`, and each record that it removed gets one more entry `DELETE`. These entries have no acting user.

So the person no longer shows up as a current member or in tokens.
Every read about the user still works with the user ID, for example `GET /users/{userId}/history`.
The person stays linked to the removed user. So the records of the person keep `userId` in their reads, and get no propagated change for it.

### Masking the data of one person

`POST /people/{id}/mask` clears what identifies a person who left, and keeps every record.
`POST /users/{userId}/mask` does the same for the person of a user.
A masked person takes no value that a mask clears. `DELETE /people/{id}/mask` and `DELETE /users/{userId}/mask` take the mask away, and the cleared values stay cleared.
A mask and an erase also remember the IDs that systems have for the person, so that the next file of a system does not make the person again. `DELETE /removed-ids` allows one ID again.
An erase also remembers the Keycloak user of the person, so that no later write makes a person for the user again. `DELETE /removed-ids?userId=` allows the user again.
See [personal-data.md](personal-data.md) for what it clears, what it keeps, and what it does not do.

### Erasing the data of one person

`DELETE /people/{id}/data` erases everything about one person for good.
`DELETE /users/{userId}/data` does the same for the person of a user.
It is the only way to erase. Applications that refer to a record by ID find nothing afterwards, so prefer masking when the records must stay.
An erase needs the role `fuhito-erase`, which `fuhito-manage` does not give. See "Roles" below.

It removes the person record with its names, the employments, and the periods of service with their terms and assignments. It also removes the roles over org units, the qualifications, and the reporting lines of the person as a report and as a manager. The IDs that systems have for these records go with them.
The change log keeps its entries about them, because they hold only IDs.
It works for a person whose user is still in Keycloak, for one whose user was removed, and for one who never had a user.
The change log gets one entry that says who erased the data of which person. Its resource ID is the ID of the person. It has nothing else about the person.
The erase adds no entry for each row it removes. That one entry stands for all of them, also for the reporting lines where the person is the manager.

## Entities

Keycloak finds the JPA entities of the jar when it builds the server.
The extension does not list them in `JpaEntityProvider.getEntities()`.
Keycloak ignores that method and plans to remove it.

For this reason the server must be built again after the jar is added or updated.

- `kc.sh start-dev` and `kc.sh start` build the server when needed.
- `kc.sh start --optimized` does not. Run `kc.sh build` first.

## What today is

Several things depend on what today is. They are the default of `asOf`, the assignments in tokens, the sync from user attributes, the end date that the removal of a user writes, and the check before masking.

The date never comes from the time zone of the server.
Each realm says where it is with two realm attributes.

| Realm attribute | Meaning | Default |
|---|---|---|
| `fuhito.timeZone` | The time zone of the realm, for example `Asia/Tokyo` | None. A realm must set it. |
| `fuhito.dayStart` | The time of day when the date changes, as `HH:mm` | `00:00` |

With a day start of `04:00`, the date changes at 04:00 in the time zone of the realm.
At 03:59 on April 1, today is still March 31.

A realm with no time zone gets 409 with `realm.time_zone_missing` from every endpoint.
An unknown time zone gets `realm.time_zone_invalid`, and a bad day start gets `realm.day_start_invalid`.

Two paths must not fail because of a setting. They are a login with the token mapper and the removal of a user.
When the time zone is missing or bad there, UTC decides what today is, and the log has a warning.

Stored dates are plain calendar dates. They are never converted between time zones.
The time zone matters only to decide which date it is now.

### An org unit in another time zone

A realm can have org units in more than one time zone, for example a branch in another country.
Any org unit can set its own time zone, its own day start, or both.

- `PUT /org-units/{id}/time-settings` with `{"version": 3, "timeZone": "America/New_York", "dayStart": "04:00"}` sets them.
- A value that is left out is removed. A body with only `version` removes both.
- An unknown time zone gets 400 with `org_unit.time_zone_invalid`, and a bad day start gets `org_unit.day_start_invalid`.
- The time zone is the ID in the form that Java gives back, such as `America/New_York`, `UTC`, or `+09:00`. A form that Java would write in another way, such as `+9`, `+0900`, or `UTC+9`, gets `org_unit.time_zone_invalid` too, so the unit keeps the text that the request sent.
- `GET /org-units/{id}` shows the two values that the unit itself sets.

The units below use the same settings.
The nearest setting at the unit or above it wins, and the realm decides the rest.
The time zone and the day start are looked up one by one. So a unit can set only a day start and keep the time zone from above.
The parents of today, as the realm sees it, are used for this.

The date of the org unit decides these.

| What | Which date |
|---|---|
| A read about one org unit with no `asOf`. They are the unit itself, its children, its subtree, its path, its members, and the holders of roles over it. | The date of that unit |
| `GET /users/{userId}/assignments` and `GET /people/{id}/assignments` with no `asOf`, and the assignments in tokens | Each assignment is judged on the date of its own unit |
| The sync from user attributes | The date of the org unit that the department matches |

The date of the realm decides everything else.
That is `GET /org-units` with no `asOf`, the names of people, the periods of service, the qualifications, the managers and the reports, the end date that the removal of a user writes, and the check before masking.

A person can work in two time zones.
A change on April 1 then shows in one of them some hours before the other.
That is on purpose. Each place sees the change when its own April 1 starts.

A read with `asOf` never depends on a time zone.

On a day when the clocks change for summer time, the date can change up to one hour early or late when the day start is not `00:00`.

## Admin REST API

The endpoints are under `/admin/realms/{realm}/fuhito`.
The caller needs an access token for the admin API, the same as for the other admin endpoints.

### Roles

The extension adds five roles to the client `realm-management` of every realm. Keycloak keeps its own admin roles there, such as `manage-users` and `manage-organizations`.

| Role | What it gives | Contains |
|---|---|---|
| `fuhito-view-structure` | Reads of the org structure | |
| `fuhito-view-people` | Every read, the data of people included | `fuhito-view-structure` |
| `fuhito-manage` | Every read, and every write but a restore and an erase | `fuhito-view-people` |
| `fuhito-restore` | `POST /restore`, and what `fuhito-manage` gives | `fuhito-manage` |
| `fuhito-erase` | `DELETE /people/{id}/data` and `DELETE /users/{userId}/data`, and every read | `fuhito-view-people` |

- Give a role to the service account of each application that calls the API. An application that only draws the tree gets `fuhito-view-structure`, and learns no grade, no status, and no staff number.
- Keycloak 26.8.2 takes a token at its Admin REST API only with the client scope `kc-admin-api`. The clients `admin-cli` and `security-admin-console` have it. Another client gets 401 until it has the scope. Keycloak 26.8.0 has no such scope and asks for none. See "Accessing the Admin REST API with your own clients" in the Server Administration Guide of Keycloak.
- An application that writes also needs the systems that it writes for, see [The systems that a client may write for](#the-systems-that-a-client-may-write-for).
- Every application also needs the org units that it reads and writes, see [The org units that a client may read and write](#the-org-units-that-a-client-may-read-and-write).
- The roles of Keycloak for users, such as `query-users`, `view-users`, and `manage-users`, give no access to the API by themselves. But some of them let their holder get it.
    - A holder of `manage-users` can give a role of the extension to itself or to any user, directly or through a group. Keycloak guards only its own admin roles against that. Such a holder can also set the password of a user who has the role, and log in as that user.
    - A holder of `manage-clients` can make a role of another client contain a role of the extension. A holder of `manage-realm` can make a role of the realm contain one, with a partial import.
    - A holder of `manage-realm` can also put a new role in place of a role of the extension, with a partial import that overwrites. The new role contains what the import gives. No user holds it, and no role contains it. The next start of the extension adds what the extension sets itself, and it takes nothing away.
    - The endpoints of roles change and remove no role of the client `realm-management`. Keycloak answers 403, also to an administrator of the master realm.
    - So give `manage-users`, `manage-clients`, and `manage-realm` only to someone who may also have every role of the extension.
- At its start, the extension looks at the roles that contain a role of the extension, and at the roles that these contain. For each pair that it did not set itself, it writes a warning to the log of Keycloak, with the ID of the realm and the names of the two roles. It refuses nothing, and it does not look again until the next start.
- A write of the extension changes no user, group, role mapping, or organization of Keycloak. The one exception is a mask with `clearKeycloakName=true`, see "Data of Keycloak" below. So an application that writes the org structure needs no power over the users of Keycloak.
- Applications decide what a user may do from the assignments in tokens and from the reads of the API. So a holder of `fuhito-manage` decides what these applications allow. Give the role only to the administrators and to the service accounts that write the data of record.
- A restore and an erase each need a role of their own, and `fuhito-manage` gives neither.
    - A restore can replace every row of the realm. It also sets what no other write sets, such as the version of a resource, the time of a mask, and the announcement of a change order.
    - Nothing brings erased data back, not even a restore of an older export.
    - So give `fuhito-restore` and `fuhito-erase` to the people and the tools that restore or erase, and not to an application that only writes the data of record.
    - `fuhito-erase` does not contain `fuhito-manage`. So a tool for requests to delete personal data reads and erases, and does no other write. A mask needs `fuhito-manage`.
- `realm-admin` contains `fuhito-manage`, `fuhito-restore`, and `fuhito-erase`, so an administrator of the realm may do everything.
- The master realm has a client `{realm}-realm` for each realm. It gets the same five roles, and the role `admin` of the master realm contains its `fuhito-manage`, `fuhito-restore`, and `fuhito-erase`. An administrator in the master realm checks those the same way as the admin roles of Keycloak.
- The extension adds the roles to every realm when the server starts, and to a new realm when it is created.
- The roles have the prefix `fuhito-`, so that no role that Keycloak adds later has the same name.
- Fine-grained admin permissions do not apply to the data of the extension. They still apply to the data of Keycloak below.

The org structure is the org units with their children, subtree, path, and history, the hierarchies, the reference items with the history of their names, their kinds, the definitions of free attributes, and the version.
Every other read has data of people, and needs `fuhito-view-people`. The members of an org unit and the holders of roles over it are among them.
A reader of the structure sees the ID of the Keycloak organization that an org unit links. A reader of people also sees its alias in an export. Neither tells anything else about the organization.

### The systems that a client may write for

A write names a system with `source`, such as `hr` or `payroll`. [IDs in other systems](concepts.md#ids-in-other-systems) says what a system is.
The realm lists for each client the systems that the client may write for. The client is the one that the access token of the caller was issued to.
Without the list, each holder of `fuhito-manage` could give the ID of the HR system to another person. The next file of the HR system would then change the wrong person.

| Realm attribute | Client | Value | Default |
|---|---|---|---|
| `fuhito.sources.{clientId}` | A client of the realm | The names of the systems, with a space between them | None. The client writes for no system. |
| `fuhito.masterSources.{clientId}` | A client of the master realm that calls for the realm | The same | The same |

For example, the realm gives the HR sync and the payroll sync a client each.

| Realm attribute | Value | What it gives |
|---|---|---|
| `fuhito.sources.hr-sync` | `hr` | The client `hr-sync` writes for `hr` |
| `fuhito.sources.payroll-sync` | `payroll import` | The client `payroll-sync` writes for `payroll` and for `import` |

A client needs a system only for a write that uses it.

| Write | Uses the system of `source` |
|---|---|
| A create with `source`, with or without `externalId` | Yes |
| A `PUT` of a resource, or `PUT /external-ids`, with an `externalId` that the resource does not have | Yes |
| `DELETE /external-ids` of a stored ID | Yes |
| `DELETE /removed-ids` with `source` and `externalId`, which allows an ID again that a mask or an erase removed | Yes |
| A row of an import with no `id`. It finds its thing by `externalId`, or makes a new one | Yes |
| A row of an import that names another thing by an external ID, such as `parentExternalId` or `personExternalId` | Yes |
| A row of `externalIds` in an import that gives another ID, or that removes one | Yes |
| A `PUT` with the `source` and the `externalId` that a read gave, or with neither | No |
| `PUT /external-ids` with the ID that the resource has | No |
| A row of an import with `id`, with the `source` and the `externalId` that the thing has, or with neither | No |
| A row of an exported CSV file that is loaded again | No |
| A create with no `source` | No |
| `DELETE /removed-ids` with `userId`, which allows a user again whose person was erased | No |

- A write that uses a system that the list does not have gets 403 with `source.not_allowed`. The error names the system in `source`, the client in `client`, and the realm attribute in `setting`. Nothing is written.
- An import with one such row fails as a whole with that error. It is no error of a row in the report.
- The caller learns that it may not write for a system before it learns that an ID names another resource.
- No value stands for every system. List each one.
- `import` is a system like any other. A document that names no `source` has it, so its client needs `import` in the list.
- The removal of a resource takes its IDs with it and uses no system. A transfer to another employer gives the IDs to the copies and uses none.
- A restore uses no system. It needs `fuhito-restore`.
- The sync from user attributes uses no system. It writes for `scim` itself, and its caller names nothing. A client needs `scim` in its list only to write for `scim` in another write.
- A read uses no system. `GET /external-ids/lookup` finds a resource by the ID of any system.
- The list is for the client, and not for the user. A list for a public client such as `admin-cli` or `security-admin-console` holds for every user who logs in through it and has `fuhito-manage`.
- The list goes by the client ID. A client that is removed and made again with the same client ID has the list again. So remove the realm attribute with the client.
- A realm can have a client with the client ID of a client of the master realm. Each has a realm attribute of its own, so one never gets the systems of the other.
- A holder of `manage-realm` sets realm attributes. A holder of only `manage-clients`, `manage-users`, or `fuhito-manage` does not, so a service account cannot give itself a system.
- The realm attribute is read at each request.
- A name of a system has letters, digits, `_`, `.`, and `-`, starts with a letter or a digit, and has at most 64 characters. A value with another part gets 409 with `source.setting_invalid` on each write that uses a system. The error names the realm attribute in `setting` and its value in `value`.

### The org units that a client may read and write

The realm names for each client the org units that the client may read and write. Every org unit below them in the default hierarchy belongs to the range too.
A client with no such setting reads and writes nothing, also when its user has `fuhito-manage`.

| Realm attribute | Client | Value | Default |
|---|---|---|---|
| `fuhito.allowedOrgUnits.{clientId}` | A client of the realm | IDs of org units, with a space between them, or `*` for the whole realm | None. The client reads and writes nothing. |
| `fuhito.masterAllowedOrgUnits.{clientId}` | A client of the master realm that calls for the realm | The same | The same |

For example, the HR sync has the whole realm, and the shift application of one hospital has only that hospital.

| Realm attribute | Value |
|---|---|
| `fuhito.allowedOrgUnits.hr-sync` | `*` |
| `fuhito.allowedOrgUnits.shift-app` | The ID of the hospital |

#### Reads

| Read | What a client with a range gets |
|---|---|
| Org units, their tree, path, and history | The range, and the org units above it up to the root in each hierarchy |
| Reference items, kinds, hierarchies, and definitions of free attributes | All |
| People and their qualifications | The people with an assignment in the range that holds today or later, and the people with no assignment that holds today or later |
| Assignments | The ones of a visible person in the range, past ones too |
| Periods of service and employments | The ones of a visible person with an assignment in the range, or with no assignment at all |
| Managers of a visible person, and holders of a role over a visible org unit | All. A manager or a holder outside the range has only the IDs. |
| Reports of a visible person | The ones in the range |
| Change orders | The ones for an org unit in the range, and the ones with no `orgUnitId` |
| The change log and the effective changes | All. They have IDs and no names. |
| The last run of the sync from user attributes | All. It has counts only. |
| The CSV files of `GET /imports/csv/{list}` | The same as the lists |
| `GET /export/{list}` | 403. It needs `*`, because an export with gaps is no backup. |

- The range has each org unit that is in it today or on a later date. So the new hospital of a ward sees the ward and its people before the move, and the old hospital no longer sees them after it.
- A person who moved out of the range is no longer visible. So a list of the members on a past date can have gaps.
- A person who works inside and outside the range is visible, but the assignments outside are not. No response tells that something is left out.
- The people who left and the new people with no assignment yet are visible to every client that has a range.
- A read of one thing outside the range gives the same 404 as a read of a thing that does not exist. So does a lookup by an external ID or by a user ID.
- A count, a search, and a filter use only what the client sees.
- A write outside the range tells with its 403 that the thing exists.
- The claims in tokens follow the mapper, and not this setting.

#### Writes

What a write needs depends on what it is about.

| Write | Needs in the range |
|---|---|
| An org unit, its end, and its time settings | The org unit |
| A new org unit | The parent |
| A move of an org unit | The org unit, the old parent, and the new parent |
| A step of a reorganization | The same as the single write |
| An assignment, and a role over an org unit | The org unit. A move needs both org units. |
| A write that takes the primary assignment from another assignment | The org units of both |
| A person, a period of service, a qualification, a reporting line, a mask, and an erase | The org unit of every assignment of the person that holds today or later |
| A new person, and a person with no assignment that holds today or later | At least one org unit that exists |
| A transfer of all people of an employer | The same as a transfer of each person |
| A change order with `orgUnitId` | That org unit. A `PUT` with another org unit needs both. |
| A link to a Keycloak organization | The org unit. The permission of Keycloak below is also needed. |
| `PUT /external-ids` and `DELETE /external-ids` | What a write of the resource needs |
| An org unit with no parent | `*` |
| A change order with no `orgUnitId` | `*` |
| A reference item, a kind, a hierarchy, and a definition of a free attribute | `*` |
| `DELETE /removed-ids`, a restore, and a run of the sync from user attributes | `*` |

- The range counts on every date from today on that the write holds for. A move of an org unit out of the range next April ends the range for the time from next April.
- A write that ends before today counts on the hierarchy of today.
- An org unit that has ended has no parent today. So only a client whose setting names it, or a client with `*`, still writes it.
- An employer can be outside the range. A period of service asks only for the assignments of its person.
- A write outside the range gets 403 with `org_unit.not_allowed`. The error names the org unit in `orgUnitId`, the client in `client`, and the realm attribute in `setting`. The value `*` in `orgUnitId` is the whole realm. Nothing is written.
- An import checks each row. Every row outside the range is an error in the report, and nothing is written. A row that changes nothing passes.
- An org unit in the setting that does not exist gives nothing. The other org units of the setting still count.
- A value with a part that is no ID gets 409 with `org_unit.setting_invalid` on each read and each write. The error names the realm attribute in `setting` and its value in `value`.
- The setting does not limit which change order a write names in `changeOrder`.
- As with the systems, the setting is for the client and not for the user, it goes by the client ID, and it is read at each request. Only a holder of `manage-realm` sets it.

### Data of Keycloak

A request that changes data of Keycloak, or that says something about it, also asks for the permission of Keycloak.

| Operation | Also needs |
|---|---|
| Link an org unit to a Keycloak organization, or remove the link | The permission to manage that organization, such as `manage-organizations` |
| A mask with `clearKeycloakName=true` | The permission to manage that user, such as `manage-users` |

A link says that an org unit stands for an organization. An application may trust it to match the two. So a caller that sets or removes a link must be allowed to manage that organization. A link that replaces another one asks for it on both organizations.

An end of an org unit with a link asks for nothing more.

A read asks for no permission of Keycloak. So a role of the extension reads the values below, which Keycloak itself gives only to a holder of `view-users` or `view-organizations`.

| Value of Keycloak | Role | Where |
|---|---|---|
| The first name and the last name of a user that a person is linked to | `fuhito-view-people` | `name` of a person with no names in its record, and the text `q` of `GET /people` |
| The username of a user that a person is linked to, and of the users that a change order names | `fuhito-view-people` | The lists `people` and `change-orders` of an export |
| The alias of the Keycloak organization that an org unit is linked to | `fuhito-view-people` | The list `org-units` of an export |
| Whether a user with an ID exists | `fuhito-view-people` | A read by user. It answers 404 and `user.not_found` for a user that it does not know |
| Whether a user with a username exists | `fuhito-manage` | A row of an import with a username, also in a dry run. It fails with `import.username_unknown` for no user |
| The first name and the last name of any user | `fuhito-manage` | A holder can link a person to any user, by ID or by username, and then read the person |

- An export has the usernames and the aliases because a restore on another server finds a user by username and an organization by alias. The IDs differ there.
- The API gives no email, no attribute, and no credential of a user, and no list of the users of the realm.
- The text `q` of `GET /people` does not search the username or the email. No read of a person has them, and a count would tell them one letter at a time.
- Asking for `view-users` here would not guard these values better. An application that reads people would then need a role that reads every user of the realm in Keycloak, with the email and the attributes.
- So give `fuhito-view-people` and `fuhito-manage` only to an application that may know these values.

### Plans that are not announced

A plan for a reorganization is often secret until it is announced.
The realm attribute `fuhito.structure.daysAhead` keeps a caller with only `fuhito-view-structure` from reading the structure too far ahead.

| Realm attribute | Value | Default |
|---|---|---|
| `fuhito.structure.daysAhead` | The number of days after today that the caller may read, 0 or more | None. The caller reads every date. |

With this attribute, such a caller is limited in these ways.

- A read with a later `asOf` gets 403 with `structure.too_far_ahead`. Today is the date of the realm.
- The history of an org unit has every period, so a read of it gets 403 too. So does the history of a reference item.
- The successions of an org unit leave out those after the limit.
- An org unit shows no end of its details after the limit, because that is the date of a later change. A reference item shows no end of its names after the limit for the same reason.
- An org unit that starts after the limit is unknown to the caller. A read by its ID answers as for no org unit, with 404 and `org_unit.not_found`. These are the unit itself, its children, its subtree, its path, and its successions.
- `GET /external-ids` and `GET /external-ids/lookup` find no org unit that starts after the limit.

The limit does not hide that a write happened.

- The `version` of an org unit and of a reference item counts every write of the resource, also a write for a date after the limit. So the caller can see that an org unit or a reference item got a write. It cannot see what the write changed, or for which date.

A read with no `asOf` reads today. For an org unit with its own time zone, that can be the day after the date of the realm.
A caller with `fuhito-view-people` has no limit.
A value that is not such a number gets 409 with `structure.days_ahead_invalid` for the callers that it limits.

### Accept-Language

The extension checks the `Accept-Language` header of each request when Keycloak asks it for its root resource.
Keycloak has checked the token and the realm of the caller then.
So the check comes before the query, the body, the roles of the extension, and every read and write.

- The header follows RFC 9110, sections 12.5.4 and 12.4.2. Each element of its list is a basic language range of RFC 4647, such as `ja` or `en-US`, or `*`. It can have one weight `q`, with a value such as `0`, `0.5`, `0.123`, `1`, or `1.000`.
- A header in another form fails with 400 and `invalid.header`, which names `Accept-Language` in `field` and the first bad element in `value`. So `ja;q=2`, `ja;q=.5`, `ja;q=0.5555`, `en_US`, `ja;level=1`, and `ja;q=0.5;q=0.4` fail.
- `q` can be in either case, and spaces and tabs can go around `;` and `,`. An empty element, as in `ja, , en`, is ignored, as RFC 9110 section 5.6.1 asks.
- The message of this error is in English, because the header cannot give its language.
- The check keeps the tag of the request in an attribute of the Keycloak session. It is the tag with the highest `q` above 0 other than `*`, the first one on a tie, as the header writes it. The names of a read and the messages of errors both come from it. Only the messages turn it into a `Locale`, which finds their bundle. No code of the extension reads the header with `getAcceptableLanguages()` of JAX-RS.

A caller without the role gets 400 for such a header.

### Request bodies

The role is checked before the body is read.
JAX-RS reads the body of a request before it calls the endpoint, and the endpoint checks the role.
So a request filter in the provider jar checks the role of every endpoint with a body first.
These endpoints need `fuhito-manage`, and `POST /restore` needs `fuhito-restore`.
A caller without the role gets 403 for any body, also for one that is not JSON, and the server does not read it.
Keycloak still takes the bytes of the body, up to its own limit.

Every endpoint but `POST /restore` takes a body of at most 10 MiB, which is the default limit of Keycloak.
A larger body fails with 413 and `request.too_large`, which gives the largest number of bytes in `max`.
A large restore needs a higher limit of Keycloak, and Keycloak has only one limit for all requests.
So a second request filter keeps the limit for the other endpoints of the extension.
A body with a `Content-Length` is refused before it is read.
A chunked body has no length, so it is refused when the server has read 10 MiB of it.
A limit of Keycloak that is lower still holds. Keycloak then answers with 413 and an empty body.

The extension reads the JSON body of its own endpoints with a JAX-RS `MessageBodyReader` in the provider jar.
Keycloak registers it when it builds the server with the jar.
It reads only the records of the extension, which are the bodies of its endpoints.
So every endpoint of Keycloak reads its body as before.
The reader uses the JSON settings of Keycloak and adds four checks.
A body that gives one key twice in one object fails with 400 and `invalid.duplicate_key`, which names the key with its path.
Keycloak itself would keep the last value.
A key that the body does not have fails with 400 and `invalid.unknown_key`, which names the key with its path, such as `steps[1].nmae`.
This holds for every body of the extension, also for an import and a restore.
Keycloak itself would answer with an error that names a Java type of the extension and a line and a column, with no error code and no path.
The reader turns on the setting of Jackson that rejects an unknown key, so the check holds even if Keycloak turns it off.
An endpoint of Keycloak answers an unknown key with the error of Keycloak as before.

A value of another JSON type than its field fails with 400 and `invalid.type`, which names the field with its path and the type of the field, such as `integer`.
Keycloak itself would turn the value into the type of the field, so that `3.7` became `3`, `"false"` became false, `1` became true, and `123` became `"123"`.
A value that Jackson cannot turn, such as `"x"` for a number, would fail with an error that has no error code and no path.
The reader turns off these conversions on a copy of the `ObjectMapper` of Keycloak, so the mapper of Keycloak keeps its settings.
`ObjectMapper.copy()` works only for a mapper of the class `ObjectMapper` itself, which is the one that Keycloak makes.

- `MapperFeature.ALLOW_COERCION_OF_SCALARS` is off, so a text, a boolean, or another type of number does not become a number or a boolean. A whole number still becomes a decimal number, because `80` is the same number as `80.0`.
- `DeserializationFeature.ACCEPT_FLOAT_AS_INT` is off, so a number with a decimal point or an exponent does not become a whole number.
- The coercion configuration of a text fails for a number and a boolean, which the feature above does not cover.
- `null` for a primitive field fails. The reader wraps the deserializer of each primitive to do this. `DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES` would also fail a primitive that a body leaves out, such as `dryRun` of an import.

An endpoint of Keycloak turns such a value into the type of its field as before.

A whole number outside the range of its field fails with 400 and `invalid.out_of_range`, which names the field with its path and the limits in `min` and `max`.
Jackson fails such a number with an `InputCoercionException`, which is not an error of the type, and names the Java type `int` or `long` as its target.
The reader takes the limits from that type.
The whole numbers of the bodies are `int` and `long`, and the columns `INT` and `BIGINT` have the same range, so every whole number that the reader takes can be stored.
A row of an import reads its values from a tree, and that error had no path there, so the reader of a row adds the key of the row to it.
Jackson does not read a number with more than 1000 characters, which `StreamReadConstraints` sets.
Such a number fails with 400 and `invalid.too_long`, which names the field with its path and the `max`, whatever the field.
The reader tells this error apart only by its text, as it does for a key twice, and the parser is still at the number, which gives the path.
Keycloak itself would answer both with an error that has no error code and no path.
An endpoint of Keycloak answers such a number with the error of Keycloak as before.

A decimal number is read as it is written.
Keycloak itself reads a decimal number of a value with no type, such as a value of `attributes`, as a `double`.
So `1e400` became infinity and was stored as the text `"Infinity"`, and `50.000000000000001` became 50.
A row of an import is first read as a tree, which held every decimal number as a `double` too, so a percentage of a row was rounded before its check.
The reader turns on `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS`, so that a tree holds a `BigDecimal`.
It turns off `JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES`, so that the tree keeps the number as it is written, such as `50.10`.
A value with no type reads its numbers with a deserializer of `Number` of the reader.
A decimal number that a `double` gives back the same becomes that `Double`, which is the value that Keycloak gave before.
Another one stays a `BigDecimal`, which the check of a definition of the type `NUMBER` rejects.
So a stored value has the Java type that it gets when it is read back from its JSON column, and a row of an import that matches what is stored changes nothing.
A decimal number whose exponent is beyond what a `BigDecimal` holds, such as `1e9999999999`, makes Jackson throw a `NumberFormatException`.
It fails with 400 and `invalid.number`, which names the field with its path and the number in `value`, whatever the field.
The parser is still at the number, which gives the path.

An ID that the extension makes is the text of a UUID in lower case, such as `9b2f4e0a-6c1d-4f3b-8a7e-5d2c1b0a9f8e`.
Each kind of ID has a Java type of its own, such as `OrgUnitId`, and the reader takes only that form for it.
Another text fails with 400 and `invalid.id`, which names the field with its path and the text in `value`.
So `nope`, a UUID in upper case, a UUID in braces, and `1-2-3-4-5`, which Java reads as a UUID, fail.
An empty text or one of only spaces fails with `invalid.blank`, and a value of another JSON type fails with `invalid.type`, as for a text.
A write used to look such a text up and fail with the error of a missing resource of its field, such as `assignment.org_unit_unknown`.
The ID of a Keycloak user, organization, or realm can have another form, so the reader takes it as a text.
A JSON import reads the IDs of its rows with the same reader, so a bad one fails the whole document with its path, such as `orgUnits[0].parentId`.
A CSV import checks the same form for each cell of an ID, and a bad one fails its row.
A restore reads the IDs of its rows with the same reader, so a bad one fails the whole document with its path, such as `orgUnits[0].versions[0].id`.

Other bad JSON fails as it does in Keycloak.

### Query parameters

The extension checks the query of each request to its own endpoints with a JAX-RS `ContainerRequestFilter` in the provider jar.
Keycloak registers it in the same way as the reader of the bodies.
Quarkus REST runs a request filter only for the method that answers the request, after every resource locator on the way.
The filter gets that method from `ResourceInfo`. It checks only a method of a class of the extension.
So every endpoint of Keycloak takes its query as before.

- A method takes the names of its `@QueryParam` parameters. A write also takes `changeOrder`. These are the query parameters that [openapi.yaml](openapi.yaml) lists for each operation.
- A request with another query parameter fails with 400 and `invalid.unknown_parameter`, which names the parameter in `field`. Quarkus REST would drop it.
- The case of each letter counts. Quarkus REST itself finds a parameter in any case, so `asof` used to work as `asOf`. Now it fails.
- A request that gives one query parameter twice fails with 400 and `invalid.parameter_twice`, which names it. Quarkus REST would take the first value. Two names that differ only in case count as one parameter given twice.
- A parameter of the type `Integer`, `int`, `Long`, or `long` is a whole number, such as `first`, `max`, the `after` of the change log, and the `version` of a `DELETE`. Its value has the form of a whole number of JSON. It has only the digits 0 to 9, with `-` in front for a negative number, and no `0` in front of another digit. Another value fails with 400 and `invalid.type`, which names the parameter in `field` and has `integer` in `type`. So `abc`, `1.5`, `1e2`, `+5`, `05`, a value with a space around it, a full-width digit such as `５`, and an empty value fail. Quarkus REST would answer 404 to `abc`, and would take `+5`, `05`, and `５` as 5, and an empty value as no value. A value of the type `String` gave such a version as none, which failed with `version.required`.
- A whole number outside its limits fails with 400 and `invalid.out_of_range`, which names the parameter in `field` and the limits in `min` and `max`. The limits are the `minimum` and the `maximum` of [openapi.yaml](openapi.yaml), or else those of the type. `first` takes a number from 0 to 2147483647, `max` from 0 to 1000, the `after` of the change log from 0 to 9223372036854775807, and `version` from -9223372036854775808 to 9223372036854775807. A page used to read a larger `max` as 1000, and a negative `first` or `max` as 0. A test checks that the filter and the document give the same limits.
- A parameter of the type `boolean` or `Boolean` takes only `true` or `false`, as a boolean of JSON does. JSON has them only in lower case, so `True` and `TRUE` fail too. Another value fails with 400 and `invalid.type`, which names the parameter in `field` and has `boolean` in `type`. So `abc`, `1`, `yes`, a value with a space around it, an empty value, and a name with no value, such as `?dryRun`, fail. Quarkus REST would read such a value of a `boolean` as false, so a typo in `dryRun` wrote the import. It would read such a value of a `Boolean`, such as `seconded`, as no value. The parameters of these types are `dryRun`, `roots`, `nearest`, `includePath`, `includeInactive`, `includeDescendants`, `clearKeycloakName`, `all`, `replace`, `clearValues`, and `seconded`.
- A parameter of any other type, such as `String`, is a text. This holds for a date such as `asOf` or `effectiveDate`, for a value of a fixed set such as `status`, and for a cursor such as `after`. An empty value, a name with no value, such as `?q`, and a value of only spaces fail with 400 and `invalid.blank`, which names the parameter in `field`. A space is a character for which `String.isBlank` is true, as for a text in a JSON body, so a no-break space is no space. Quarkus REST would read an empty value as no value. So `asOf=` read today, `q=` kept every person, and `effectiveDate=` failed with `invalid.required`, which said that the parameter was missing. A parameter that is left out has no value as before.
- A parameter of the type of an ID that the extension makes, such as `orgUnitId`, `personId`, `employerId`, and the `changeOrder` of a write, takes only the text of a UUID in lower case, as a JSON body does. Another value fails with 400 and `invalid.id`, which names the parameter in `field` and the value in `value`. Quarkus REST would pass any text to the endpoint, and the list was empty. The `resourceId` of `GET /change-log` can name a realm, so it is a text.
- A test checks that the filter checks each parameter by the type that [openapi.yaml](openapi.yaml) gives it.
- A JSON body gives the same errors for the same faults.
- The check reads no data, and the request fails before the method runs. So nothing is written.

The filter runs after Keycloak checked the token and the realm of the caller, and before the extension checks its roles.
A request with no token still gets 401.
A caller without the role gets 400 for a query that the endpoint does not take or a value that its schema does not allow, and 403 for any other query.
The 400 tells such a caller nothing that the OpenAPI document does not.

A JAX-RS `ParamConverterProvider` in the provider jar reads each ID of the path of a request to the extension, such as `{id}` of `GET /org-units/{id}`.
An ID in another form than the text of a UUID in lower case gets 404 with the error of a missing resource of its kind, such as `org_unit.not_found`, as an ID that names nothing does.
Quarkus REST would answer 404 with no error code, because the type of the ID does not take the text.
Quarkus REST reads the path after the request filters, so a bad query fails first.
A caller without the role gets this 404 for a read. A write checks its role in a filter, so such a caller gets 403.
The ID of a Keycloak user in a path, such as `{userId}`, can have another form, and is not checked.

The `Link` header of a list is the URL of the request without `first` and with `after`.
Every list that has the header takes `after`, so the next page passes the check too.

### Responses

A request with no token gets 401.
A caller without the role or the permission gets 403.
A query that the endpoint does not take gets 400, also for a caller without the role. See "Query parameters" above.
So does a bad `Accept-Language`. See "Accept-Language" above.

A response leaves out every field that has no value.
For example, an org unit with no end date has no `validTo` field.

## Dates

Dates have the form `YYYY-MM-DD`, from `0001-01-01` to `9999-12-31`.
A date in another form or outside that range fails with 400 and `invalid.date`, which names the field.
This holds for every date of a write, of an import, of a restore, and of a query, such as `asOf`.
A period includes its `validFrom` date and does not include its `validTo` date.

Read endpoints take an `asOf` date.
The default is today, as the realm defines it. See "What today is" above.
A read that takes `asOf` fails with 400 when it cannot use the date, so that no date is dropped.
`asOf` with `all=true` of the qualifications of a person or a user fails with `invalid.not_together`.
`asOf` with a CSV export of a list that has no date fails with `csv.export_no_date`.

A list that grows with the realm is read in pages. These lists take `first` and `max`.

- `GET /org-units`, and the children, the subtree, the members, and the role holders of an org unit. These are `GET /org-units/{id}/children`, `GET /org-units/{id}/subtree`, `GET /org-units/{id}/members`, and `GET /org-units/{id}/role-holders`.
- `GET /people`, and the reports and the unit roles of a person. These are `GET /people/{id}/reports` and `GET /people/{id}/unit-roles`. The same reads by the ID of a Keycloak user are paged too. These are `GET /users/{userId}/reports` and `GET /users/{userId}/unit-roles`.
- `GET /employments`, `GET /periods-of-service`, `GET /assignments`, `GET /qualifications`, and `GET /unit-roles`.
- `GET /hierarchies` and `GET /ref-items`.
- `GET /change-orders`, the writes of a change order in `GET /change-orders/{id}/changes`, `GET /change-log`, and `GET /effective-changes`.

`first` is the number of entries to skip. `max` is the largest number of entries to return.
`max` is 100 by default, and takes a number from 0 to 1000. `first` takes a number from 0. A number outside these limits fails with 400 and `invalid.out_of_range`, which names the parameter and the limits. It is not read as another number.
A read with fewer entries than `max` has reached the end.

A list that has a cursor is better read with it. These are `GET /org-units`, `GET /people`, `GET /employments`, `GET /periods-of-service`, `GET /assignments`, `GET /qualifications`, `GET /unit-roles`, and `GET /org-units/{id}/members`.

- A response with a full page has the header `Link` with the URL of the next page and `rel="next"`. Follow it until a response has no such header.
- The URL has the parameter `after` with a cursor. The cursor says where the next page starts, so a late page costs as much as the first one. With `first`, the database counts past every skipped row.
- A full page can be the last one. The next page is then empty and has no header.
- A cursor is plain text. It is the name of its format and the values of the last row of the page, for example `people.v1__<person ID>` or `members.v1__<org unit ID>__<display order>__<first date>__<assignment ID>`.
- It is not a secret. It has only values that the caller already got, and it cannot widen what the caller may read.
- The name says which list the cursor belongs to. A cursor of another list gets 400 with `invalid.cursor`.
- When the order of a list changes, its format gets a new version. A cursor of the old version gets 400, and the caller starts again from the first page.
- A request gives `after` or `first`, not both.
- The cursor of the org units has only the ID of the last unit, for example `org-units.v1__<org unit ID>`. The other values of the order come from that unit on the date of the request. A unit that does not exist on that date gets 400 with `invalid.cursor_unit`.
- The cursor of the members names the org unit of the last row. With `includeDescendants=true`, the next page starts after the place of that unit in the tree. A unit that is not in that tree on the date of the request gets 400 with `invalid.cursor_unit`.

Each paged list has a count, a read of its own at the path of the list plus `/count`. For example, `GET /org-units/{id}/members/count` counts the members of an org unit.

- It takes the filters of the list, without `first`, `max`, and `after`. It returns the number of entries on all pages, for example `{"count": 123}`.
- The database counts with the same conditions as the list. A filter with a bad value fails the same way as on the list.
- It needs the same permission as the list.
- A caller that only follows the pages does not pay for the count.
- The count of the change log counts from the first entry. It does not take the sequence number `after`.

The export of a realm, `GET /export/{list}`, is read in pages with `max` and `after`. It has no count, because a backup reads every page to the end.

The history of one resource is returned whole. So are the other lists of one person, such as the assignments, the managers, and the qualifications. The reports of a person are read in pages, because the head of a large org unit has many. So are the unit roles of a person.

`GET /org-units` lists every org unit of a date at any depth, or the ones that match its filters. The filters apply together. The list is not in tree order.
`GET /org-units?roots=true` lists the org units with no parent, the roots.
A caller goes down from them with `GET /org-units/{id}/children`, or reads one branch with `GET /org-units/{id}/subtree`.
A subtree comes in tree order. Each parent comes before its children.
Siblings follow the display order, then the phonetic name, then the name. A unit with no phonetic name comes after the ones that have it.
The list of every org unit has the same order as siblings, and then the ID.
The database orders the names, so the order of two names follows the collation of the database.
The database also walks the subtree, so a read of one page does not load it into memory.
The path of an org unit is read with a walk upward from the unit. The assignments of a person and the managers of a person use the same walk.

### Writes of two products at once

Every resource has `version`, in a read of it and in each entry of a list.
A new resource has 1, and each write counts it up by one.
A write of a part of a resource counts up the version of the whole resource.
The parts are the periods and the parents of an org unit, the terms of a period of service, the periods of an assignment, the names of a reference item, and the IDs that other systems have for a resource.
A write by another endpoint or by Keycloak counts it up too, such as an import, the attribute sync, a mask, the removal of a user or of an organization in Keycloak, a change of the name of a user in Keycloak, and a change of the realm attribute `fuhito.nameOrder`.
A restore keeps the versions of the export. It takes a version from 1 to 9007199254740991, the largest whole number that a client in JavaScript reads exactly.
A version never wraps around, because a version that wrapped would be one that a caller read long before.
A write of a resource whose version is the largest `long` fails with 500 and writes nothing. The extension counts up with `Math.addExact`, and checks the version of an ID of another system before Hibernate counts it up. The removal of an organization in Keycloak and a change of the realm attribute `fuhito.nameOrder` count up in the database, which fails such a count-up, as PostgreSQL does with `bigint out of range`.
No write gives such a version, since a restore gives at most 9007199254740991 and each write adds one.
The work location and the cost center that apply come from other org units. A change of a unit above counts up the version of each unit and assignment below it whose read changes, and records a propagated change of each. See "The work location and the cost center that apply" below.

A write of a stored resource names the version that the caller read. The write goes on only when the resource still has that version.
So a product cannot overwrite a change that another product made after its read.

- A `PUT` and a `POST` of an operation on a stored resource have `version` in the body, for example `PUT /periods-of-service/{id}/terms` and `POST /periods-of-service/{id}/leave`.
- `POST /change-orders/{id}/announce` and `POST /people/{id}/mask` have only the version in the body, for example `{"version": 3}`.
- A `DELETE` has it in the query, for example `DELETE /periods-of-service/{id}/end?version=3`.
- A write with no version fails with 400 and `version.required`, and writes nothing.
- A write with an old version fails with 409 and `version.conflict`, and writes nothing. The values of the error have the version of now in `version`. The caller reads again and decides.
- An operation that changes several resources takes the version of the resource that its path names. For example, `POST /periods-of-service/{id}/transfer` takes the version of the period of service, and also ends its assignments.
- A step of `POST /reorganizations` that changes a stored unit has the version of that unit. Two steps of one unit name the same version, the one that the caller read. A step of a unit that an earlier step creates has none to give. A version there fails with `reorganization.field_unused`.
- `PUT /external-ids` of a stored ID has the version of that ID, and `DELETE /external-ids` has it in the query. A new ID needs none.
- A create needs no version. The import, the attribute sync, and the restore need none either, because they load data from the system of record or from Keycloak.
- `POST /periods-of-service/transfers` and the writes of `/users/{userId}` need no version. Their path names no resource with a version.
- A write locks every stored resource that it changes, before it changes any of them, until it ends. These are the resource of its path and the other resources that the write changes.
- For example, `PUT /periods-of-service/{id}/end` also locks the assignments, the reporting lines, and the roles over org units of the period of service, and the assignments of the other periods of service of the person. A write of an assignment locks every assignment of the person, and so does `POST /staff`. Such a write can change `endedOnStart` of any of them. `POST /people/{id}/mask` also locks the periods of service, the assignments, and the qualifications of the person, and so does the removal of a user from Keycloak. `PUT /external-ids` locks the resource that has the ID.
- `POST /periods-of-service/transfers` locks every period of service of the old employer, with what the end of each one changes and every assignment of the people. With `endEmployer`, it locks the old employer too. `POST /reorganizations` locks every stored unit of its steps at the start.
- A create has no stored row of its own. `POST /reporting-lines` locks its assignment, and `POST /unit-roles` locks its period of service. `POST /periods-of-service` and `POST /staff` lock the person, and so does every other write of a period of service. So two writes of periods of service of one person check their dates in turn. So the second of two creates at the same moment reads what the first one stored. Two solid lines of one assignment end with one line and `reporting_line.solid_exists`, and two equal roles with one role and `unit_role.overlap`.
- Two org units that get the same code at the same moment have no row to lock. On PostgreSQL the exclusion constraint stops the second write. `POST /org-units` and `PUT /org-units/{id}` then fail with 409 and `org_unit.code_taken`, as the check of the application does. `DELETE /org-units/{id}/end` and `POST /reorganizations` do not name the one code in the request, so they fail with 409 and `write.aborted`. When both writes store the code at once, PostgreSQL can also find a deadlock between them. Then any of these requests fails with `write.aborted`. Only one of the two writes is stored in each case. The same request then gets the error of the check.
- Two writes that give one staff number at one employer to two people at the same moment have no row to lock either. The unique index of the employment stops the second write. `POST /periods-of-service`, `POST /staff`, and `POST /periods-of-service/{id}/transfer` then fail with 409 and `employment.staff_number_taken`, as the check of the application does. `POST /periods-of-service/transfers` can give several numbers, so it fails with 409 and `write.aborted`. Checked by `EmploymentsIT`.
- Two creates of other things with one key at the same moment have no row to lock either, such as two people with one external ID or two reference items with one code. The unique key stops the second write, and it fails with 409 and `write.aborted`. So does a write that uses something that another write removes at the same moment. The same request then gets the error of the check.
- Every write takes its locks in one order of kinds, and in the order of the IDs within one kind. So two writes that change the same resources wait for each other in turn, and never each for the other.
- A second write with the same version at the same moment waits, reads the new version, and fails with 409. A write that waits for the lock of another resource reads what the first write left.
- Each realm has one lock for its writes. A bulk write takes it alone, at its start and before anything else. The bulk writes are `POST /imports`, also as a dry run, `POST /imports/csv/{list}`, and `POST /restore`. The attribute sync takes it alone for each piece of users. Before them, it reads the users and its own rows while it shares the lock. So only a bulk write waits for that read, and the read waits for a bulk write that runs. A change of the realm attribute `fuhito.nameOrder` that puts the other part first takes it alone in the transaction of the change.
- Every other write of the realm shares this lock, before its other locks. These are the other writes of the API, the removal of a user or of an organization in Keycloak, a change of the name of a user in Keycloak, and the record of the last run of a job.
- So the other writes of the realm wait while a bulk write runs, and a bulk write waits for the writes that run. Two bulk writes of one realm run one after the other. During the attribute sync, the other writes wait for one piece at a time. Writes that share the lock do not wait for each other on it, and the writes of other realms do not wait at all.
- A change that Keycloak makes, such as the removal of a user, waits only a few seconds for a bulk write, and then fails. See [A change in Keycloak that waits for a bulk write](#a-change-in-keycloak-that-waits-for-a-bulk-write).
- Reads take no lock and never wait for a write.
- The lock is the row of the realm in `FUHITO_REALM_WRITE`. A realm gets it when it is created, and a realm from before the table gets it at its first write. The removal of the realm removes it, and a restore keeps it.
- The cleanup of the change log takes the weakest lock on that row, before it removes anything. That lock waits only for the removal of the realm, and no write waits for it. A realm with no row has no change log yet, so the cleanup skips it.
- A write that waited for the removal of its realm fails with 404 and `realm.not_found`. It does not add the row again.
- A mask with `clearKeycloakName=true` locks the row of the user in Keycloak first, before the lock of the realm. Keycloak locks the row of a user first too, when it removes the user or its realm. So the mask and such a removal wait for each other in turn. While the mask waits for a bulk write, a change of that user in Keycloak waits too.
- `POST /people/{id}/mask` with `clearKeycloakName=true` reads the user of the person before that first lock. When the person is linked to another user by the time of its lock, the mask fails with 409 and `version.conflict`, and writes nothing. A restore can make such a change and keep the version of the person. The error then has no version, because the version did not change.
- A write can still meet a row that another write changed without a lock, for example a row of an ID of another system that another write changed at the same moment. The later write then fails with 409 and `version.conflict` too. Its error has no version, because the conflict was on another row.
- A write can still lose a deadlock with a write that takes its rows in another order, such as a removal in Keycloak. PostgreSQL then stops one of them. A write of the API that PostgreSQL stops fails with 409 and `write.aborted`. So does a write whose wait for a lock runs past `lock_timeout`. A wait past `statement_timeout` fails with 503 and `request.timed_out`. This holds also for the wait for the lock of the realm at the start of a write. The write rolls back, and the same request can succeed when it is sent again later. See [Errors](#errors).

For example, a product reads a period of service, and changes its terms with the version that it read.

```
GET /periods-of-service/e-1
200 {"id": "e-1", "version": 3, ...}

PUT /periods-of-service/e-1/terms
{"version": 3, "validFrom": "2026-10-01", "workPercent": 80}
200 {"id": "e-1", "version": 4, ...}
```

A second product read the same period of service before that write. Its own write with version 3 fails, and the period of service keeps the terms of the first write.

```
PUT /periods-of-service/e-1/terms
{"version": 3, "validFrom": "2026-10-01", "workPercent": 50}
409 {"error": "version.conflict", "params": {"version": "4"}, "message": "The resource changed since it was read. ..."}
```

### A retry after a timeout

A request can time out after the extension made its change. The caller then does not know whether the write went through.
The extension keeps no copy of a response, so a request that is sent again runs again.
The caller retries safely in this way.

- An update or an operation on a stored resource has the version in its body. When the first request went through, the retry fails with 409 and `version.conflict`, and writes nothing. The caller reads the resource again and sees the change.
- A `DELETE` has the version in its query. A retry of one that went through fails with 409, or with 404 when the resource is gone.
- A create with `source` and `externalId` fails with 409 and `external_id.taken` when it is sent again. `GET /external-ids/lookup` with the same type, system, and ID finds the resource that the first request made.
- A create with another value that must be unique, such as the code of an org unit or of a reference item, fails with 409 in the same way.
- A create with no unique value can make a second resource. The caller finds the second one and deletes it.

A response with 409 and `write.aborted`, or with 503 and `request.timed_out`, is not such a timeout. PostgreSQL stopped the request, and its transaction rolled back. The caller sends the same request again later. See [A statement that PostgreSQL stops](#a-statement-that-postgresql-stops).

For example, a product creates a person with the ID of its own system. The request times out, so the product sends it again.

```
POST /people
{"name": "山田 花子", "source": "hr", "externalId": "P-1"}
409 {"error": "external_id.taken", "params": {"source": "hr", "externalId": "P-1"}, ...}

GET /external-ids/lookup?resourceType=PERSON&source=hr&externalId=P-1
200 {"resourceType": "PERSON", "resourceId": "p-1", "source": "hr", "externalId": "P-1", ...}
```

### Hierarchies

Every realm has the hierarchy `default`. A realm can create more with `POST /hierarchies`, for another view of the same org units.
An org unit has at most one parent in each hierarchy on a date.

- `PUT /org-units/{id}/parent`, `GET /org-units`, `GET /org-units/{id}`, `/children`, `/subtree`, `/path`, and `/members` take `hierarchy` with the code of a hierarchy. The default is `default`.
- In `GET /org-units`, `hierarchy` names the hierarchy of the `parentId` of each unit and of `roots=true`. It does not leave out the units that are not in that hierarchy.
- Every org unit of a response has `hierarchy`, the code of the hierarchy of its `parentId`. It is `default` for a read with no `hierarchy` parameter. The details in a history have no parent, so they have no `hierarchy` either.
- `PUT /org-units/{id}` checks `parentId` in the `hierarchy` of its body, so a read in any hierarchy is a valid body. A body with no `hierarchy` is checked in the default hierarchy. A text that is not in the form of a code fails with 400 and `invalid.code`, and a code that no hierarchy has fails with 400 and `hierarchy.unknown`.
- Every org unit is in the default hierarchy. Another hierarchy has only the units with a parent or a child in it on the date.
- The history of an org unit lists its parents in every hierarchy.
- An org unit cannot end while it has a child in any hierarchy. Its end ends its parent links in every hierarchy.
- These use the default hierarchy only. They are the `parentId` of a new org unit and of a row of the import, the reorganization, and the managers that come from the head of the unit above. `POST /org-units` and a row of the import with a `hierarchy` other than `default` fail with `invalid.value_fixed`.
- The import gives parents in other hierarchies with the list `orgUnitParents`. See [import.md](import.md).

The members of an org unit with the units below come in the same tree order.
Inside one unit, they follow the display order, then the start of the assignment.
The database applies the filters, the order, and the page.

## Endpoints

| Path | Purpose |
|---|---|
| `/ref-items` | The lists that a realm defines, such as unit types and occupations |
| `/org-units` | Org units. The list has every unit of a date, found by name, code, unit type, category, or root |
| `/org-units/{id}/children`, `/subtree`, `/path` | The tree of a date, one level, one branch, or the way up |
| `/org-units/{id}/succession` | The org units that a unit follows after a merger or a split, and the ones that follow it |
| `/people` | The people that the realm knows, with or without a Keycloak user |
| `/employments` | Employments of people, each with its periods of service. The list finds them by staff number, employer, external employer, and person. No request writes an employment |
| `/periods-of-service` | Periods of service of people, with their terms over time. The list finds them by staff number, employer, external employer, and date |
| `/assignments` | Assignments of periods of service to org units. The list has the assignments of a date across the realm, by org unit and by the filters of the members of an org unit |
| `/staff` | A shortcut that starts a period of service and adds its first assignment in one call |
| `/org-units/{id}/members` | Who works in an org unit on a date, with or without the units below. This list and the list of `/assignments` have the same shape and take the same seven filters. These are `jobTitle`, `occupation`, `kind`, `status`, `seconded`, `workLocation`, and `costCenter` |
| `/people/{id}/assignments` | Where a person works on a date |
| `/people/{id}/history` | Every period of the names, every period of service, and every assignment of a person |
| `/people/{id}/mask` | Clears what identifies a person who left, and keeps the records. A `DELETE` takes the mask away |
| `/people/{id}/data` | Erases everything about one person, for a request to delete personal data. It needs `fuhito-erase` |
| `/qualifications` | Licenses and certificates of people. The list finds them by kind and date |
| `/reporting-lines` | Links from an assignment to a manager |
| `/unit-roles` | Roles of periods of service over org units that are not membership. The list has the roles of a date across the realm, by role and org unit. An entry of this list and of the two lists below has the names of the org unit and of the role on the date. `GET /unit-roles/{id}` has the role with the IDs that other systems have for it |
| `/org-units/{id}/role-holders` | Who has a role over an org unit on a date, also from a unit above. `nearest=true` keeps only the nearest holders of each role |
| `/people/{id}/unit-roles` | The roles over org units of a person on a date |
| `/attribute-definitions` | The names and types of the free attributes of each kind of resource |
| `/ref-kinds` | The kinds of reference data, the fixed ones and the ones that the realm added |
| `/export`, `/restore` | Every stored row of the realm in pages, and the load of such an export into an empty realm. With `replace=true`, the load takes the place of the data of the realm. The load needs `fuhito-restore` |
| `/external-ids` | The IDs that systems have for a resource, and the read that finds a resource by one |
| `/removed-ids` | A `DELETE` allows an ID of a person again that a mask or an erase removed, or a user whose person was erased. The list has no read |
| `/people/{id}/managers` | The managers of a person on a date |
| `/people/{id}/reports` | The direct reports of a person on a date |
| `/people/{id}/qualifications` | The qualifications of a person on a date, or all of them |
| `/users/{userId}/...` | A shortcut to each `/people/{id}/...` path above, for the person of a Keycloak user |
| `/reorganizations` | Many org unit changes on one date, in one transaction |
| `/imports` | Many rows in one request, with a dry run |
| `/imports/csv/{list}` | The same from one CSV file |
| `/attribute-sync/run` | Builds assignments from user attributes that an identity provider fills |
| `/change-orders` | Approved instructions that cause changes, with their approver |
| `/change-orders/{id}/changes` | The writes that belong to a change order |
| `/change-log` | The writes to the realm, to follow from a sequence number or to narrow to one resource |
| `/assignments/{id}/move` | Moves a person to another org unit on a date, in one write |
| `/periods-of-service/{id}/transfer` | Moves a person to another employer on a date, in one write |
| `/periods-of-service/transfers` | Moves every person of one employer to another, for a merger. It can end the old employer |
| `/effective-changes` | The resources with a period that starts or ends in a range of dates |
| `/hierarchies` | The hierarchies of the realm. Create, rename, and delete |

[openapi.yaml](openapi.yaml) lists every endpoint with its request and its response, as OpenAPI 3.2.
The build generates it from the annotations of the REST resources.

## People and their names

A person record can have names of its own, one for each language. See [Languages](concepts.md#languages).
When it has none and it is linked to a Keycloak user, a response has the name that Keycloak keeps for the user.
The field `nameSource` says which one it is, `RECORD` or `KEYCLOAK`.
So a product does not need to ask Keycloak for the name.

Keycloak keeps a first name and a last name. The extension joins them with a space.

| Realm attribute | Meaning | Default |
|---|---|---|
| `fuhito.nameOrder` | `given-first` or `family-first` | `given-first` |

A person with no linked user must have names in the record.

### Users of LDAP and other user stores

The extension reads the name and the username of a user from the tables of Keycloak. A list and a read of one person take the same values, so they never differ.
A user that Keycloak imported, for example from LDAP with "Import Users" on, has the values of its last import or sync there.

- A read does not ask LDAP. So a new name in LDAP shows only after a sync of the federation.
- Turn on the periodic sync of the changed users. Keycloak has it off by default.
- No sync removes a user that LDAP no longer has. Keycloak removes such a user when it reads the user itself and asks LDAP, for example when an administrator opens the user. Until then the reads of the extension still give the name. End the period of service of a person who left, as for every other person.
- With "Import Users" off, or with a user store that keeps its users elsewhere, the tables have no such user. The extension then asks Keycloak for each user, one at a time. A page of 1,000 people can take 1,000 queries of LDAP.

### A change of the name in Keycloak

When Keycloak changes the first name or the last name of a user, the read of a person with no names in the record changes.
The person then gets a new version, and the change log gets a propagated change of it with the cause `KEYCLOAK_USER_NAME_CHANGED`. See "Propagated changes" below.
A person with names in the record gets none. Neither does a change that leaves the name of the read as it was, such as a change of the email or of the spaces around a name.
The removal of the user takes the name away too. See "Removal of a realm or a user".

The extension learns of a change from the events that Keycloak sends in the transaction of the change.
Its event listener is global, so Keycloak calls it in every realm. A realm does not need to store events or to list the listener.
The event of an administrator does not have the name from before the change. So the extension reads the user in a transaction of its own, which still sees the name that Keycloak had before, and compares the two names.

The user cache of Keycloak mostly answers that read. Without the cache, the read takes a second connection of the pool while the change holds one. When as many changes run at once as the pool has connections, each of them waits for a connection that another one holds.

- The read then fails when the pool stops the wait. On a test server with 10 connections, 10 changes at once waited for 20 seconds. No other request of the server got a connection during that time.
- A read that fails counts as a change of the name. So the change log never misses a new name. The person can get a new version and a propagated change when the name is the same.
- The log of Keycloak then has a warning with the IDs of the realm and of the user, and with the cause.

So keep the user cache on. The option `spi-user-cache--default--enabled` of Keycloak turns it off.

A change that sends no event gives no propagated change. The read of the person then changes with no new version.
These facts come from the source code of Keycloak 26.8.0 and 26.8.2.

| Change of the name | Event | Propagated change |
|---|---|---|
| The admin console, or `PUT /admin/realms/{realm}/users/{id}` | Admin event `UPDATE` of `USER` | Yes |
| The SCIM server of Keycloak, with `PUT` or `PATCH` of a user | Admin event `UPDATE` of `USER` | Yes |
| The account console | User event `UPDATE_PROFILE` | Yes |
| The required action to update the profile, at a login | User event `UPDATE_PROFILE` | Yes |
| A sync of an LDAP federation, by its schedule or from the admin console | None for each user. A sync from the admin console sends one admin event `ACTION` for the whole sync | No |
| A change in LDAP for a federation with "Import Users" off | None. Keycloak reads the name from LDAP each time | No |
| A login through an identity provider with the sync mode `force`, or with a mapper that sets the name | Only the events of the login, which do not say that the name changed | No |
| Another extension that sets the name | None, unless it sends one of the events above | No |

### A change of the order of the names

The realm attribute `fuhito.nameOrder` says which part comes first in the read of a person with no names in the record.
When it changes, each such read whose name has two different parts changes.
Each of these people then gets a new version, and the change log gets a propagated change of each with the cause `KEYCLOAK_REALM_NAME_ORDER_CHANGED`. The entries come in the order of the IDs of the people. See "Propagated changes" below.

The order changes no other read.

- A person with names in the record has one name in each language, and the order does not join it.
- A user with only a first name or only a last name gives the same name in either order. So does a user with the same text in both, after the spaces around them go.
- A person of a removed user has no name from Keycloak.
- No other read has the name of a person. The records of a person give the ID of the person and of its user. The change log and the exports of the extension do not join the first name and the last name.

Only `family-first` puts the last name first. Any other value, and no value, put the first name first.
So a change from no value to `given-first` changes no read and gives no propagated change. Neither does an update of the realm that sends the same value again, nor a change of another attribute.

The extension learns of the change from the event `RealmModel.RealmAttributeUpdateEvent` of Keycloak.
Keycloak sends it in the transaction of the change, for each realm attribute whose value changes, with the name and the new value. It sends it for every write through the model of Keycloak, also for one that records no admin event.
The admin event `UPDATE` of `REALM` would not do. It comes for every update of the realm, also one that changes nothing, and it has only the new representation.
Neither event has the value from before the change. So the extension reads the realm in a transaction of its own, which still sees the old value, and compares the two orders.

One change can give every person of the realm a new version. So it takes the lock of the realm alone, as a bulk write does, and reads the old value again after the lock. It finds the people in the database, and writes their versions and their entries with a few statements for the whole realm. With 50,000 such people the update of the realm takes about 1 to 1.4 seconds, and the other writes of the realm wait that long. See [performance.md](performance.md#a-change-of-the-order-of-the-names).

The extension finds these people from the names in the tables of Keycloak. A user that only a user storage provider holds, such as one of LDAP with "Import Users" off, is not there. Its person gets no propagated change, and its read changes with no new version.

These facts come from the source code of Keycloak 26.8.0 and 26.8.2.

| Change of the realm attribute | Propagated change |
|---|---|
| `PUT /admin/realms/{realm}` with the attribute in `attributes`, also from `kcadm.sh` or the admin client | Yes |
| The same request with `attributes` that leave the attribute out, which removes it | Yes |
| Another extension that calls `setAttribute` or `removeAttribute` of `RealmModel` | Yes |
| The creation of a realm with the attribute, by `POST /admin/realms` or by an import of a realm | None is needed, because a new realm has no people |
| A write to the table `REALM_ATTRIBUTE` with SQL | No. Keycloak sends no event, and keeps the old value in its cache until the cache drops the realm |

A period of service and a qualification have `personId`. They also have `userId` when the person is linked to a user.
A reporting line has `managerPersonId`, and `managerUserId` in the same way.
A request to create one of them takes either ID. With the ID of a user, the person of the user is used, and created when the user has none.
A request can also give both IDs, as a read of a person with a user has them. So a request made from a read works as sent. The user must be the one of the person. Two IDs of two people, or a user with no person, fail with 400 and `invalid.mismatch`, which names both fields. The request writes nothing.

These records read the user from the person. A write of the person that links a user, unlinks it, or links another one changes their reads.
So each period of service, assignment, qualification, and role over org units of the person gets a new version and a propagated change, and so does each reporting line where the person is the manager. See "Propagated changes" below.

- `PUT /people/{id}` and a row of `people` in an import are the writes that change the user of a person.
- A write that names a user with no person creates the person. The new person has no records yet, so nothing else changes. The sync from user attributes works this way.
- A mask keeps the user. The removal of a user in Keycloak keeps it too. So neither changes these reads.
The person of a qualification never changes. `PUT /qualifications/{id}` takes both IDs of its person, as a read has them, or leaves them out. A body with another person, or with a user that is not the user of the person, fails with 400 and `invalid.value_fixed`.
A person with no linked user gets no token claim.

### Paths by user

Each `/users/{userId}/...` path is a shortcut to the same path of the person that is linked to the user.

- A user that Keycloak does not know, and that no person is linked to, gets 404.
- A user with no person gets empty lists and an empty history.
- A mask of a user with no person creates the person, so that the masking is remembered.
- An erase of a user with no person does nothing.

## Admin events

Every successful write records an admin event, the same as the built-in admin endpoints do.
The realm stores the events when admin events are turned on in its settings.

| Resource type | Operations | Resource path |
|---|---|---|
| `FUHITO_REF_ITEM` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/ref-items/{id}` |
| `FUHITO_ORG_UNIT` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/org-units/{id}`, and the same with `/parent`, `/end`, `/succession`, `/organization`, or `/time-settings` |
| `FUHITO_PERSON` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/people/{id}` |
| `FUHITO_PERSON_DATA` | `UPDATE` for a mask and for taking one away, `DELETE` for an erase | `fuhito/people/{id}/mask`, `fuhito/people/{id}/data` |
| `FUHITO_REMOVED_ID` | `DELETE` when an ID or a user is allowed again | `fuhito/removed-ids/{id}`. The ID is the one of the entry of the list, and tells nothing about the person |
| `FUHITO_PERIOD_OF_SERVICE` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/periods-of-service/{id}`, and the same with `/terms`, `/end`, `/promotion`, `/leave`, `/return`, or `/transfer` |
| `FUHITO_ASSIGNMENT` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/assignments/{id}`, and the same with `/details`, `/end`, or `/move` |
| `FUHITO_CHANGE_ORDER` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/change-orders/{id}`, and the same with `/announce` |
| `FUHITO_QUALIFICATION` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/qualifications/{id}` |
| `FUHITO_REPORTING_LINE` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/reporting-lines/{id}`, and the same with `/end` |
| `FUHITO_UNIT_ROLE` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/unit-roles/{id}`, and the same with `/end` |
| `FUHITO_HIERARCHY` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/hierarchies/{id}` |
| `FUHITO_ATTRIBUTE_DEFINITION` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/attribute-definitions/{id}` |
| `FUHITO_REF_KIND` | `CREATE`, `UPDATE`, `DELETE` | `fuhito/ref-kinds/{code}` |
| `FUHITO_RESTORE` | `CREATE` into an empty realm, `UPDATE` for a replace | `fuhito/restore`, with the ID of the realm |

An import, a reorganization, a transfer, a promotion, and the other writes of several records record an event of each record. Each event has the path that the same write has in its own endpoint.
No endpoint writes the path `fuhito/org-units/{id}/succession`. An end that names the units that follow the unit records it, in the step `succeed` of a reorganization and in an import.
`PUT /external-ids`, `DELETE /external-ids`, and a row of `externalIds` in an import record `UPDATE` of the resource that has the ID, with the path of that resource. The event has every ID of the resource after the write, as `GET /external-ids` lists them. A delete of the last ID gives an empty list.
A restore records one event for the whole realm, with the number of rows of each list.
Checked by `AdminEventTableTest`, which compares this table with the writes in the source.

The event has the new state as its representation when the realm keeps representations.
A write of an attribute definition that fills or clears a value records an `UPDATE` of each resource whose rows it changed. Such an event has no representation, so that the write reads none of the rows back.
A failed request records no event.
A propagated change records no event. Only the write that caused it does.

## Change log

Every successful write also adds an entry to the change log of the extension.
The log is kept whether or not the realm stores admin events.

An entry has its sequence number in the realm, the time, the kind, the user who did the write, the resource type, the resource ID, the operation, the path, and the change order.
It has no state of the resource. A reader that needs the state reads the resource again.
Entries are only added. No endpoint changes or removes one.
Another system can follow the log from a sequence number. See [history.md](history.md).

The IDs that other systems have for a resource are part of it, so the entry of a resource stands for the changes of its IDs.
A write of an ID records `UPDATE` of its resource, with the type, the ID, and the path of that resource, such as `FUHITO_ORG_UNIT` and `fuhito/org-units/{id}`. These writes are `PUT /external-ids`, `DELETE /external-ids`, and a row of `externalIds` in an import.
A delete of a resource and the removal of a user in Keycloak record the entry of each record that they remove, and none of each ID that goes with it.
Checked by `AdminEventsIT.aWriteOfAnIdOfEveryKindOfResourceRecordsAnUpdateOfThatResourceAndNoneOfTheId` and `UserRetirementTest.aPeriodOfServiceThatNeverHeldGoesWithItsRolesItsIdsAndWhatContinuesIt`.

### Other records that a write changes

A write can change the stored rows of other records too. Each of those records then gets a new version and an entry of its own, of the kind `WRITE`, with the user and the change order of the write. A request to the API records an admin event of each as well.

| Write | Other records | Entry of each |
|---|---|---|
| An earlier end of a period of service, also in an import, a transfer, a merger, and the removal of a user | Each assignment, role over an org unit, and reporting line of the period of service that held on the date | `UPDATE` with the path of its end, such as `fuhito/assignments/{id}/end` |
| The same | Each one that would start on the date or later, which the end removes | `DELETE` with the path of the record |
| An earlier end of an assignment, also in an import, a move, and the sync from user attributes | Each reporting line of the assignment that held on the date | `UPDATE` with the path `fuhito/reporting-lines/{id}/end` |
| The same | Each line that would start on the date or later | `DELETE` with the path `fuhito/reporting-lines/{id}` |
| A write of an assignment with `switchPrimary` | Each other assignment of the period of service that gives up the primary flag | `UPDATE` with the path `fuhito/assignments/{id}/details` |

These entries come after the entry of the write itself. A removed record comes before the records that it refers to.

### Propagated changes

A read can give a value that comes from another resource or from Keycloak.
When such a value changes, the read of a resource changes although nobody wrote that resource.
The resource then gets a new version, in the same transaction, and an entry of its own with the kind `PROPAGATED`.
A client that holds an old read gets 409, as for any other change.

| Field | A write | A propagated change |
|---|---|---|
| `kind` | `WRITE` | `PROPAGATED` |
| `actorUserId` | The user who wrote, or absent when no user did it | Absent |
| `operation` | `CREATE`, `UPDATE`, or `DELETE` | `UPDATE` |
| `resourcePath` | The path of the request | The path of the resource, such as `fuhito/org-units/{id}` |
| `changeOrderId` | The change order of the request | The change order of the write that caused it |
| `cause` | Absent | `WRITE` for a write to the API, or the change in Keycloak, such as `KEYCLOAK_ORGANIZATION_REMOVED`, `KEYCLOAK_USER_REMOVED`, or `KEYCLOAK_REALM_NAME_ORDER_CHANGED` |
| `causeSequence` | Absent | The sequence number of the entry of the write, for the cause `WRITE` |

A write keeps its own entry, with its user and its change order. So the log still says who wrote what.
A resource gets one propagated change for each write, also when several parts of the write change its read.
The propagated changes of a request come after the entries of all its writes. Each has the time of the write that caused it.
A propagated change records no admin event.
`GET /change-log?kind=WRITE` and `GET /change-log/count?kind=WRITE` leave the propagated changes out. `kind=PROPAGATED` lists only them.

The enum `DerivedValue` lists every value that a read takes from elsewhere, what it is read from, and which writes change it.
`DerivedReads` of the integration tests reads the resources of the listed types before and after a write. It fails for a read that changed with no new version or with no entry.

| Value | Read of | Changed by |
|---|---|---|
| `keycloakOrganizationId` | Org units | The removal of the organization in Keycloak |
| `userId` | Periods of service, assignments, qualifications, and roles over org units | A link or an unlink of the user of the person |
| `managerUserId` | Reporting lines | A link or an unlink of the user of the manager |
| `endedOnStart` | Assignments | A change of the end or of the primary flag of the last period of another assignment of the person, and its create and its delete. See "The assignments whose `endedOnStart` a write changes" below |
| `name` and `nameSource` of a person with no names in the record | People | A change of the name of the linked user in Keycloak that sends an event, the removal of the user, and a change of the realm attribute `fuhito.nameOrder`. See "A change of the name in Keycloak" and "A change of the order of the names" above |
| `effectiveWorkLocation`, `effectiveCostCenter` | Org units | A change of the values of a unit above, and a move of a unit above in the default hierarchy |
| `effectiveWorkLocation`, `effectiveCostCenter` of each period | Assignments | The same, and a change of the values or a move of the org unit of the assignment |

A resource that one of the writes of a request writes itself gets no propagated change. The entry of that write names it already. For example, a step of a reorganization moves a unit below another step that gives the unit above a new work location.

#### The work location and the cost center that apply

The value that applies to a unit or an assignment comes from the record, else from the org unit, else from the nearest unit above in the default hierarchy. See [concepts.md](concepts.md).
These writes can change it for other units and for assignments.

| Write | What it changes below |
|---|---|
| `PUT /org-units/{id}` with another work location or cost center | The units below and the assignments of the unit and of the units below, from `validFrom` to the end of the details that the write replaces |
| `PUT /org-units/{id}/parent` in the default hierarchy, also with no parent | The unit itself, the units below, and their assignments, on the dates of the new parent |
| A step `change` or `move` of `POST /reorganizations` | The same as the two writes above |
| A row of `orgUnits` or `orgUnitParents` in `POST /imports`, and the same rows in `POST /imports/csv/org-units` and `POST /imports/csv/org-unit-parents` | The same as the two writes above |

Other writes of org units change no such read.

- A new unit has no unit and no assignment below it yet.
- The end of a unit and a later end need no unit and no assignment below it after the end. A unit with children or assignments then fails to end. The start of a unit never moves.
- A rollup unit is not in the default hierarchy. A unit gets a rollup type only when it has no parent and no child there, so nothing below it changes.
- A move in another hierarchy changes nothing, because the values come down the default hierarchy only.
- `PUT /org-units/{id}` that keeps the work location and the cost center changes nothing below.
- A code of a reference item never changes.
- `POST /restore` replaces every row of the realm, and has its own entry.

The write finds the reads that changed in the database. It reads what applies below the unit on the dates that it changes, before it writes and after.
The database walks down from the unit, so the change of a small unit reads only its own branch. Only a read that really changed gets a new version and a propagated change.
A unit below with a value of its own, and its members, keep their versions. So does an assignment with a value of its own.

A read of an org unit is on a date, and a change from a later date changes the read of the unit on that date. So a unit below gets a propagated change at once.
A read of an assignment gives each period the values on its date nearest to today. So a change from a later date changes only a period that is read on a date of the change, such as a period that starts on or after it. The period of today keeps its read, and keeps its version.
When that date comes, the read of the period of today changes with the date, with no write and no entry, as every read that depends on today does. A reader that wants the values of a later date reads the org unit on that date.
With org units in other time zones, today is the date of the org unit of the assignment.

A write that can change the reads of other resources holds the lock of its realm alone, as an import does. These are the writes of the table above, apart from a change of the details that keeps the work location and the cost center. That one shares the lock, as before.
A move in another hierarchy changes no other read, and holds the lock alone too. The move checks that the new parent is not below the unit, and no other move may change the parents between that check and its write.
The write decides before it takes the lock, from its request and the stored details of the unit. Its version check makes that decision hold, because another write of the unit between the two would fail the check.
There is no threshold of a number of reads. A count before the lock could be wrong by the time the write holds the lock. And a write that shares the lock while it compares the reads below could miss a change of another write that runs at the same time, such as a new work location of an assignment. The change of a team of the bench realm holds the realm for about 0.1 seconds, and a new work location of the whole company, which changes 47,000 reads, for about 1.2 seconds. See [performance.md](performance.md).

### The assignments whose `endedOnStart` a write changes

`endedOnStart` of an assignment lists the other assignments of the person whose last period ends on its start with the primary flag of its first period. So only the end and the primary flag of the last period of an assignment count for the lists of the others. A write notes them for each assignment that it changes, creates, or removes. After the write, it reads the first periods of the assignments of the same people from the database, in every period of service. An assignment that starts on an old or a new end gets a new version and a propagated change when its list is not the same any more.

| Write | Can change `endedOnStart` of another assignment |
|---|---|
| `POST /assignments`, also with `switchPrimary` | Yes. The new assignment ends on the start of another, and a holder of the primary flag can give it up on its last day |
| `PUT /assignments/{id}/details`, also with `switchPrimary` | Yes, when the primary flag of the last period changes, of this assignment or of a holder |
| `PUT /assignments/{id}/end` and `DELETE /assignments/{id}/end` | Yes |
| `POST /assignments/{id}/move` | Yes. The old assignment ends on the date, and the new one ends where the old one did |
| `DELETE /assignments/{id}` | Yes |
| `PUT /periods-of-service/{id}/end` | Yes. The end ends or removes assignments, also of a person with other periods of service |
| `DELETE /periods-of-service/{id}/end` | No. The assignments stay as they are |
| `POST /periods-of-service/{id}/transfer` and `POST /periods-of-service/transfers` | Yes. The old assignment ends on the date, and its copy ends where the old one did |
| `POST /staff` | Yes, for a person who comes back. The new assignment can end on the start of a later one |
| `POST /periods-of-service/{id}/promotion` | No. It keeps the dates and the primary flag |
| A row of `assignments` or of `periodsOfService` in `POST /imports` and in `POST /imports/csv/{list}` | Yes, as the same write of the API does |
| The sync from user attributes | Yes, when it adds, ends, or removes its assignment |
| The removal of a user in Keycloak | No. It removes every assignment of the person that starts today or later, so no list that stays changes |
| `POST /reorganizations` and the other writes of org units | No. An org unit cannot end while an assignment holds there |

An assignment that the write itself changes has the entry of that write, and gets no propagated change.
The propagated change names the entry of the write that changed the other assignment. In an import, that is the row that did it.

### Keeping the log

The entries of writes are kept for good.
A scheduled task removes the propagated changes that are older than the realm keeps them.

| Realm attribute | Value | Default |
|---|---|---|
| `fuhito.changeLog.keepPropagatedDays` | The number of days to keep a propagated change, 0 or more | 90 |

- The task runs once a day by default. The server option `spi-admin-realm-restapi-extension--fuhito--change-log-cleanup-interval` sets the number of seconds between two runs. A value below 1 fails the start of Keycloak.
- The first run comes 15 minutes after the start of Keycloak, or after one interval when that is shorter. So a node that restarts every day still runs it.
- In a cluster, one node runs it at a time, with the same runner as the scheduled tasks of Keycloak itself.
- It takes the weakest lock on the row of the realm. That lock waits only for the removal of the realm. See [Writes of two products at once](#writes-of-two-products-at-once).
- It reads the value of a realm while it holds that lock, right before it removes the entries of the realm.
- A realm with a value that is not such a number keeps every propagated change. Each node logs one warning for it.
- A failure in one realm is logged and does not stop the other realms.

A read of the log that would leave out a removed propagated change fails with 410 and `change_log.cursor_expired`. See [history.md](history.md).

A write belongs to a change order when its request has the query parameter `changeOrder` with the ID of the order.
For example, `PUT /org-units/{id}/end?changeOrder={orderId}`.
A request that names an unknown change order gets 400 and writes nothing.
A read does not take `changeOrder`, so a read with it gets 400 with `invalid.unknown_parameter`.

The valid period of a row says when a fact is true.
The change log says when the system learned it, from whom, and under which approval.

Removal of a user from Keycloak removes no entry. A mask and an erase do not change or remove entries either.

## Errors

An error response has a stable code, the values that belong to it, and a message for people.

```json
{
  "error": "ref_item.code_taken",
  "params": {"kind": "UNIT_TYPE", "code": "hospital"},
  "message": "The code \"hospital\" is already used for the kind UNIT_TYPE."
}
```

Clients should rely on `error` and `params`. The text of `message` can change.
The language of `message` is the tag of `Accept-Language` that gives the names, as [Accept-Language](#accept-language) says.
English and Japanese exist. Any other language, and a request with no such tag, gets English.
A header that is not in the form of RFC 9110 gets 400 and `invalid.header`, with the message in English.
To add a language, add a `messages_xx.properties` file next to the others.
A failed request writes nothing. Only a sync from user attributes keeps the pieces that it finished, because each piece is a transaction of its own.

| Status | Meaning |
|---|---|
| 400 | A value in the request is bad |
| 403 | The caller may not do this, for example write for a system that the realm does not list for its client |
| 404 | The target does not exist in the realm |
| 409 | The request conflicts with existing data |
| 410 | A read of the change log would leave out a propagated change that is removed |
| 503 | PostgreSQL stopped a statement of the request, for example one that ran too long |

### A statement that PostgreSQL stops

PostgreSQL can stop a statement of a request. The request then gets an error of the extension by the SQL state, and not 500 from Keycloak.
This holds for every request of the API, reads included. It also holds while a write waits for the lock of its realm at its start.

| SQL state | When it happens | Status | Error |
|---|---|---|---|
| `40P01` | A deadlock. PostgreSQL stopped this transaction | 409 | `write.aborted` |
| `55P03` | A wait for a lock ran past `lock_timeout` | 409 | `write.aborted` |
| `40001` | A serialization failure. It does not happen at READ COMMITTED, the default of Keycloak | 409 | `write.aborted` |
| The class `23`, such as `23505` | The write broke a rule of the database, such as a unique key or a foreign key | 409 | `write.aborted` |
| `57014` | A statement ran past `statement_timeout`, also while it waited for a lock. A statement that an administrator stops with `pg_cancel_backend` gives the same state | 503 | `request.timed_out` |

- `write.aborted` says that another write ran at the same time. The same request can succeed when it is sent again later.
- A write checks the rules of the database before it stores anything. So it breaks one only when another write stores or removes something after the check. The same request then gets the error of the check, such as `external_id.taken` or `ref_item.unknown`. A request that breaks the same rule each time has found a fault of the extension.
- Two writes have an error of their own for a broken rule. A code of an org unit that the request names gets `org_unit.code_taken`, and a restore gets `restore.conflict` with the name of the rule.
- `request.timed_out` is not always a conflict. A heavy statement times out again until the time limit of the database changes. A read takes no lock of a row, so it mostly meets only this one.
- Both errors have no values in `params`, as the client does the same for every cause. The log of PostgreSQL has the cause, because it logs each error with its statement by default.
- For a broken rule, the log of PostgreSQL also has values of the row in a line `DETAIL`, such as an external ID. Set `log_error_verbosity` of PostgreSQL to `terse` to leave that line out. The log of Keycloak gets only the first line of the message, which names the rule and has no value of the row.
- The response has no `Retry-After`. The extension does not know when the request would succeed.
- The transaction of the request rolls back, as for every other error.

#### The time limit of a statement

A statement that never ends holds a connection of the pool that Keycloak shares with every realm. So the extension sets a time limit for each request of the API.

- The limit is for one statement, and not for the whole request. It is `statement_timeout` of PostgreSQL, set for the transaction of the request. An import in pieces sets it for each piece.
- The limit is 300 seconds by default. The server option `spi-admin-realm-restapi-extension--fuhito--statement-timeout` sets the number of seconds. A value below 1 or above 2147483 fails the start of Keycloak.
- The extension only makes the limit shorter. When the database, or the role of Keycloak, has a shorter `statement_timeout`, that one stays.
- The limit also holds for the statements that Keycloak itself runs in the same transaction after the extension set it.
- It does not hold outside the API. The token mapper, the event listeners, and the scheduled tasks run with the limit of the database.

The default is the time after which the transaction of a request of Keycloak times out. A request with a longer statement fails at its end, so the default stops no request that would succeed. The time of a statement includes its wait for a lock, such as the wait of a write for an import that holds the lock of its realm alone. A shorter limit stops such a write with 503.

An operator should give the role of Keycloak a shorter `statement_timeout`, which then holds for every statement of Keycloak too. `temp_file_limit` stops a statement that fills the disk before it runs out of time.

#### A change in Keycloak that waits for a bulk write

Three changes that Keycloak makes share the lock of the realm, in the transaction of Keycloak. They are the removal of a user, the removal of an organization, and a change of the name of a user whose person has no names. A bulk write holds that lock alone, so these changes wait for it. Each one that waits holds a connection of the pool that Keycloak shares with every realm.

So such a change waits only a few seconds for the lock, and then fails. Keycloak makes no part of the change, and the same request can succeed when it is sent again later.

- The wait is 5 seconds by default. The server option `spi-jpa-entity-provider--fuhito--lock-wait` sets the number of seconds. A value below 1 or above 2147483 fails the start of Keycloak.
- It is `lock_timeout` of PostgreSQL, set only while the change takes the lock of the realm. The extension only makes it shorter. When the database, or the role of Keycloak, has a shorter `lock_timeout`, that one stays.
- The removal of a user and the removal of an organization fail with the status 503. The body has `unknown_error`, as for every server error of Keycloak. The log of Keycloak has the cause at ERROR, with the ID of the realm.
- Keycloak hides the error of an event listener. So the update of a user fails later, when Keycloak ends its transaction. The admin API then answers 400. The log of Keycloak has the cause at ERROR.
- The writes that hold the lock alone for a short time end before the wait does. On a test machine, a fill of an attribute for 50,000 people held it for about 2 seconds. See [performance.md](performance.md).
- An import of 10 MiB held the lock for 24 to 300 seconds on a test machine. During such an import, these changes fail.

The removal of a realm does not wait for the lock in this way. Neither does a change of the realm attribute `fuhito.nameOrder`, which is a bulk write itself.
- Keycloak logs nothing for an error response of the extension. So the extension writes one line at WARN to the log of Keycloak for each such failure, with no stack trace. The line names the method, the path, the status, the code, the SQL state, and the message of PostgreSQL.

```
PUT /admin/realms/acme/fuhito/org-units/123 failed with 409 write.aborted. PostgreSQL stopped a statement with 40P01: deadlock detected.
```

A long job gets the same codes.

- The sync from user attributes lists a user whose statement PostgreSQL stopped in `failed`, with the error of the table above. The sync goes on with the other users. See [scim.md](scim.md). The log gets one line at WARN for the user, with no stack trace.
- A sync that PostgreSQL stops keeps the same code in `error` of its last run.

```
The sync from user attributes failed for the user with the ID 4f0c2a6e-58b1-4c39-9a0e-7d3e1b2c5f80 with request.timed_out. PostgreSQL stopped a statement with 57014: canceling statement due to statement timeout.
```
