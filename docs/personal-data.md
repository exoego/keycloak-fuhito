# Personal data

This document explains what the extension stores about a person, and the three ways to handle the data of a person who left.

It describes what the software does. It is not legal advice.
Which way a law requires depends on the law, the country, and the reason for keeping the data.

## What is stored about a person

| Data | Where |
|---|---|
| The Keycloak user ID | The person record, change orders, and the change log |
| The names and the phonetic names in each language, of every period | The person record |
| The staff number | Employments |
| The number of a license or certificate | Qualifications |
| The ID in another system | The IDs that systems have for people, periods of service, assignments, qualifications, reporting lines, and roles over org units |
| Why the person was on leave | The terms of a period of service |
| Why a period of service ended | Periods of service |
| Free values that the realm defines | The attributes of people, the terms of periods of service, assignments, and qualifications |
| Text that can name the person | The title, the note, and the external reference of change orders |
| Where and when the person worked, with job title and occupation | Periods of service, assignments, reporting lines, and roles over org units |

The change log keeps who wrote, when, and the IDs of what was written. It keeps no other data about a person.

The email address and the credentials of a person are in Keycloak, not in this extension.
The name of a person with a Keycloak user is in Keycloak. The person record can also have one.
A person with no Keycloak user has the name only in the person record.

## Three ways

| | Keep | Mask | Erase |
|---|---|---|---|
| How | Remove the user from Keycloak, or do nothing | `POST /people/{id}/mask` | `DELETE /people/{id}/data` |
| Records and their IDs | Stay | Stay | Gone |
| Org units, job titles, occupations, dates | Stay | Stay | Gone |
| The names in the person record, of every period | Stay | Cleared | Gone, with the person record |
| Staff number, license numbers, the IDs in other systems, leave reasons, end reasons, free attributes | Stay | Cleared | Gone |
| A later write that gives a person one of its IDs in other systems | Passes | Fails until the ID is allowed again | Fails until the ID is allowed again |
| A later write that names its Keycloak user | Finds the person | Finds the masked person | Fails until the user is allowed again |
| The entries of the change log, which hold only IDs | Stay | Stay | Stay |
| Can be undone | Yes | No. The mask can be taken away, and the cleared values stay cleared | No |
| Later writes of the cleared values | Pass | Fail until the mask is taken away | Nothing to write to |
| Applications that refer to a record by ID | Find it | Find it | Find nothing |

### Keep

Removing a user from Keycloak keeps everything.
It ends the open period of service on that day, so the person is no longer a current member.
See [keycloak-integration.md](keycloak-integration.md).

### Mask

Masking removes what identifies the person directly, and keeps the structure of the history.

- It works only for a person with no period of service that is open today or starts later.
- It works for a person with a Keycloak user, for one whose user was removed, and for one who never had a user.
- `POST /users/{userId}/mask` masks the person of a user.
- A person who is still linked to a user keeps the name that Keycloak has. The responses still show it.
- `clearKeycloakName=true` on the request also empties the first and the last name of that user. The username, the email, and the attributes of the user stay.
- A user from a read-only user store cannot be changed. The mask then fails with `person.keycloak_name_read_only` and writes nothing. Mask without the parameter, and remove the name in the store that owns the user.
- Keycloak may ask a user with no name to fill the profile at the next login.
- A leave reason such as sick leave tells of the health of the person. So the mask clears it, and keeps the status.
- An end reason such as a dismissal tells as much. So the mask clears it, and keeps the end date. A count of the people who left by reason needs the reasons, so take it before the mask.
- The history of the person has `maskedAt` afterwards.
- The change log records who masked which person ID.
- Masking again keeps the first time.

#### A masked person takes no cleared value

A file from the HR system often still has the person who left. Without a rule, the next import would write the name and the staff number back.
So a write that gives a masked person a value that a mask clears fails with 409 and `person.masked`. The error has the person ID in `id` and the name of the value in `field`.

| Value | `field` | Writes that fail |
|---|---|---|
| The names and the attributes of the person | `names`, `attributes` | `PUT /people/{id}` |
| The staff number | `staffNumber` | A new period of service, `POST /staff`, a transfer to another employer |
| The leave reason and the attributes of the terms | `leaveReason`, `attributes` | A new period of service, `PUT /periods-of-service/{id}/terms`, `POST /periods-of-service/{id}/leave` |
| The end reason | `endReason` | `PUT /periods-of-service/{id}/end`, a transfer to another employer |
| The attributes of an assignment | `attributes` | A new assignment, `PUT /assignments/{id}/details` |
| The number and the attributes of a qualification | `number`, `attributes` | A new qualification, `PUT /qualifications/{id}` |
| An ID that another system has for the person or for a record of the person | `externalId` | Every write that gives one, and `PUT /external-ids` |

- The records of the person are the periods of service, the assignments, the qualifications, the roles over org units, and the reporting lines. A reporting line is a record of the person who reports and of the manager.
- A row of an import that gives such a value gets the same error, and the import writes nothing. See [import.md](import.md).
- Every other write passes. A date, an org unit, a job title, a grade, and a status can still be corrected, and a record can be removed.
- A new period of service with no staff number passes too. So a `POST /staff` with no staff number works, and the sync from user attributes starts the period of service of a user who comes back without the staff number. The person stays masked.
- A transfer of all people of an employer with an end reason fails when one of them is masked, and moves nobody. Take the mask of that person away first.

#### Taking the mask away

A person who comes back needs the name and the staff number again. Take the mask away first.

- `DELETE /people/{id}/mask?version=` takes the mask of a person away. `DELETE /users/{userId}/mask` does it for the person of a user.
- It needs the role `fuhito-manage`.
- What the mask cleared stays cleared. The caller writes the values again.
- The response has the version of the person after the write, so `PUT /people/{id}` can follow with no read between. It has no `maskedAt`.
- The history of the person has no `maskedAt` afterwards. A later mask sets a new time.
- The change log records who took the mask of which person ID away.
- A person with no mask gets 404 and `person.not_masked`.

### Erase

Erasing removes the person record, and every row about the person.
The change log keeps its entries about the person, because they hold only IDs. It gets one more entry that says who erased the data of which person ID.
The realm also keeps the person ID and the time of the erase. A restore uses them to erase the person again.
Apart from them, it keeps only a hash of each ID that a system has for the person and a hash of the ID of its Keycloak user, as "The IDs that a mask or an erase removed" explains below.
Change orders stay as they are. See "Change orders" below.
An erase needs the role `fuhito-erase`. The role `fuhito-manage` is not enough, because nothing brings erased data back. A mask needs only `fuhito-manage`, because a restore of an export from before the mask brings the data back.

### The IDs that a mask or an erase removed

The system that sent a person often still has the person. Its next file would make the person again, with the name and the staff number.
So a mask and an erase remember each ID that a system has for the person. A write that gives a person such an ID fails with 409 and `external_id.removed`.

- A row of an import with such an ID gets the error, and the import writes nothing. So take the person out of what the system sends.
- Only the IDs of the person are remembered. The IDs of the periods of service and of the other records are not.
- `DELETE /removed-ids?source=&externalId=` allows one ID again, for a person who comes back. It needs `fuhito-manage`, and a client that may write for the system. An ID that is not in the list gets 404 and `external_id.not_removed`.
- A masked person who comes back needs both steps. Take the mask away, and allow the ID again.
- The change log records who allowed an ID again and when. It does not record the ID.

An erase also remembers the Keycloak user of the person. Keycloak often still has the user, and a write that names the user makes a person for a user that has none.
So a write that makes a person for that user, or links a person to it, fails with 409 and `person.user_erased`.

- This holds for a new person and a `PUT` of a person with `userId`, for a new period of service, a new qualification, and `POST /staff` with `userId`, for a reporting line with `managerUserId`, for a mask of the user, and for a row of an import with `userId` or `username`.
- The sync from user attributes lists the user in `failed` with `person.user_erased`, and goes on with the other users. So take the department away from the user, or remove the user from Keycloak. See [scim.md](scim.md).
- A mask remembers no user, because the masked person stays the person of its user.
- An erase of a user who has no person removes nothing and remembers nothing.
- `DELETE /removed-ids?userId=` allows the user again, for a person who comes back. It needs `fuhito-manage`. A user who is not in the list gets 404 and `person.user_not_erased`.
- The change log records who allowed a user again and when. It does not record the user.

The realm keeps a hash of each ID and of each user, and nothing else about them.

- A row of the list has no person and no time. The time would lead to the person, because the change log has the time of each mask and each erase.
- The hash is HMAC-SHA256 with a key of the realm. The same ID gives another hash in another realm. No API gives the key or the list.
- The hash is a pseudonym, and it does not hide the ID from someone who reads the database. That reader has the key too, and can try each ID that the system could have given. A million IDs take less than a second.
- The same holds for a user. That reader has the users of the realm too, and can try each of them.
- An export has neither the list nor the key. A restore keeps the list of the realm, and adds the IDs and the users of the people that it erases again. A realm on another server that is filled from an export knows only those.

An export of the realm has the data of people as it is stored. An export taken before a mask or an erase still has what they removed. A restore of such an export erases those people again after the load, so erased data does not come back. A mask comes back as the export has it, because a masked person stays in use. A person masked after the export gets the data of the export back, and needs a mask again. Copies of the export file itself are not changed. Remove old export files that you no longer need.

A system that follows the change log may hold copies of the cleared or removed data.
The mask entry and the erase entry tell it which person ID to clean up. See [history.md](history.md).

### Change orders

A change order is a record of an instruction and not of one person. So neither a mask nor an erase changes it.

- The title, the note, and the external reference are free text, and they can name the person. Correct them with `PUT /change-orders/{id}`, also when the change order is in use.
- `approverUserId`, `requesterUserId`, and `announcedByUserId` keep the ID of a user who was masked or erased. The approver and the requester of a change order in use do not change. See "What a change order says" in [history.md](history.md).

### Other copies

- Keycloak keeps admin events with the representation of each write when the realm asks for it. A mask and an erase do not change them. Use the settings of admin events in Keycloak to limit what they keep and for how long.
- The last run of the sync keeps the users and the values that matched nothing, until the next run replaces it. It also keeps each user that it could not handle, with the error. A user whose person was erased is among them with `person.user_erased`, for as long as the user has a department.

## What masking does not do

Masking is not always enough to make data anonymous. Check these points before relying on it.

- **A small org unit can identify a person by structure alone.** "The head of ward 3 from 2020 to 2024" is one person, with or without a staff number.
- **The user ID stays.** An application that stores the same ID next to a name can still tell who it was. Masking in the extension does not reach that application.
- **A user ID from a user federation can hold a username.** The ID of a user that Keycloak made itself is random. The ID of a federated user has the form `f:{provider}:{external id}`.
- **Change orders are not masked.** Their text can name the person, as "Change orders" above explains.
- **Names of org units and reference items are not masked.** A unit that is named after a person keeps that name.
- **Qualifications keep their kind and their dates.** A rare kind of qualification can point to one person.

When these points matter, erase the data, or remove the link in the other application too.

## Notes on laws

These notes explain why the three ways exist. They do not replace a check by someone who knows the law.

- Some laws require an employer to keep records of a worker for a number of years after the worker left. Erasing at once can be wrong.
- Many privacy laws treat data that can no longer be linked to a person as outside their scope. Data that is only hidden behind an ID that someone can still resolve usually stays inside.
- Many privacy laws ask to keep no more data than the purpose needs. Masking after the person left removes the fields that the history does not need.
