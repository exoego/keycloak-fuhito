# History and dated changes

This document explains how dated changes behave.
Each rule names the integration test that checks it. The tests are in `src/integrationTest`.

## Two kinds of time

| Question | Where the answer is |
|---|---|
| When is a fact true? | The valid period of a row, `validFrom` and `validTo` |
| When did the system learn it, from whom, and under which approval? | The change log |

A valid period includes its `validFrom` date and does not include its `validTo` date.
A missing `validTo` means that the fact has no end.

For example, a rename that takes effect on 2027-04-01 can be stored on 2027-02-10.
The valid period of the new name starts on 2027-04-01.
The change log entry has the time of 2027-02-10.

## Resources with history

| Resource | What has a valid period |
|---|---|
| Org unit | Its details with its code, and its parent in a hierarchy |
| Period of service | The period of service itself, and its terms |
| Assignment | Its details |
| Reference item | Its names |
| Person | Its names |

Each resource keeps its ID through all changes.
The code of an org unit is part of its details, so a reorganization can give a unit a new code on a date.
No two org units have the same code on the same date. A code that one unit gives up on a date is free for another unit from that date.
The ID is the key that never changes. So is `source`, the name of the system that made the resource. The IDs that systems have for a resource have no history. A write replaces them.

### Reference items keep their old names

A reference item, such as a job title or a unit type, keeps its old names for old dates.
Only the names have valid periods. The kind and the code never change. A `PUT` with another kind or code fails with 400 and `invalid.value_fixed`. The display order, the attributes, `active`, and the marks have no dates.
The item itself has no dates either. Data of any date may use it.

- `POST /ref-items` takes `validFrom`. Without it, the first names hold for every date.
- `PUT /ref-items/{id}` with `validFrom` keeps the old names for the dates before it. A date inside stored names, a date in the past, and the first date of stored names follow the rules of a change on a date below.
- `PUT /ref-items/{id}` without `validFrom` changes the names of today. This fits a fix of a typo.
- A `PUT` can give `name` and `validTo` of a read. They must be the ones of the names that the `PUT` changes. Others fail with 400 and `invalid.value_fixed`. So a read of an old date with no `validFrom` does not change the names of today.
- A date before the first names of an item gets its first names. A write on such a date gives names from that date until the first names start.
- Names that are the same as the names of the date make no new period. Another primary language is a change of the names.
- `GET /ref-items`, `GET /ref-items/{id}`, the role names of the three lists of roles over org units, and the CSV file of `GET /imports/csv/ref-items` show the names of their date. `GET /ref-items/count` takes no date, because every item has names on every date.
- `GET /ref-items/{id}/history` lists the names of every period, oldest first.
- A write of names counts up the version of the item, and adds an entry to the change log.

A new code is still the way when the meaning changes, for example when one job title splits into two. Add a new item, move the data to it from the date, and deactivate the old item.

Checked by `RefItemsIT.aRenameFromADateKeepsTheOldNameForEarlierDates`, `RefItemsIT.createsAnItemWithNamesFromADate`, and `UnitRolesIT.listsTheRolesOfADateAcrossTheRealmInPagesByIdWithTheirNames`.

### People keep their old names

A person keeps its old names for old dates. A name changes for many reasons, such as a marriage or a naturalization.
Only the names have valid periods. One period has the names of every language and the primary language.
The link to a Keycloak user, the attributes, and the IDs of other systems have no dates. The person itself has no dates either.

- `POST /people` takes `validFrom`. Without it, the first names hold for every date.
- `PUT /people/{id}` with `validFrom` keeps the old names for the dates before it. A date inside stored names, a date in the past, and the first date of stored names follow the rules of a change on a date below.
- `PUT /people/{id}` without `validFrom` changes the names of today, and makes no new period. This fits a fix of a typo.
- A `PUT` can give `name`, `phoneticName`, and `validTo` of a read. They must be the ones of the names that the `PUT` changes. Others fail with 400 and `invalid.value_fixed`. So a read of an old date with no `validFrom` does not change the names of today.
- A date before the first names of a person gets its first names. A write on such a date gives names from that date until the first names start.
- Names that are the same as the names of the date make no new period. Another primary language is a change of the names.
- The periods of a person have no gap, and the last one has no end.
- `GET /people`, `GET /people/count`, and `GET /people/{id}` take `asOf`. A person has the names of that date, with their `validFrom` and `validTo`. The text `q` matches the names of that date only, so an old name finds a person only on an old date.
- A `PUT` with no names removes the names of every period of a person with a Keycloak user. `validFrom` with no names fails with 400 and `person.valid_from_needs_names`. A person with no user still needs names.
- A person with no names shows the name of its Keycloak user on every date. Keycloak keeps no old names.
- `GET /people/{id}/history` and `GET /users/{userId}/history` list the names of every period in `versions`, oldest first. A person with no names has none.
- `GET /effective-changes` lists a person on each date that its names start or change. See [Learning when a dated change takes effect](#learning-when-a-dated-change-takes-effect).
- A write of names counts up the version of the person, and adds an entry to the change log. The change log has no name.
- A mask and an erase remove the names of every period.
- The reason of a change of names is not stored.
- An import row takes `validFrom`. A new person without it gets names for every date, and a stored person without it gets the names from the effective date of the import. See [import.md](import.md#people). The CSV file of `GET /imports/csv/people` has the names of its date.
- The export has the names of every period. A restore rejects names that overlap, names with a gap, and last names with an end.

Checked by `PersonNamePeriodsIT.aRenameFromADateKeepsTheOldNameForEarlierDates`, `PersonNamePeriodsIT.namesFromADateStartThereAndAnEarlierDateGetsThem`, `PersonNamePeriodsIT.aWriteWithNoNamesRemovesEveryPeriodOfAPersonWithAUser`, `PersonNamePeriodsIT.aWriteGivesTheEndOfTheNamesThatItChangesOrNone`, `PersonNamePeriodsIT.aMaskRemovesTheNamesOfEveryPeriod`, `PersonNamePeriodsIT.theHistoryOfAPersonListsTheNamesOfEveryPeriod`, `PersonNamePeriodsIT.anImportRowGivesNamesFromItsDateOrFromTheEffectiveDate`, `PersonNamePeriodsIT.theCsvFileOfPeopleHasTheNamesOfItsDateAndLoadsAgainOnThatDateWithNoChange`, `EffectiveChangesIT.thePersonComesOnceOnEachDateThatItsNamesStartOrChange`, and `RealmExportIT.aRestoreKeepsEveryPeriodOfTheNamesOfAPerson`.

## Reading

- Every read of a tree or a list takes `asOf`. It returns what is true on that date.
- The default of `asOf` is today. The realm decides what today is with its time zone and its day start. An org unit can set its own. See [keycloak-integration.md](keycloak-integration.md).
- `GET /org-units/{id}/history` returns every period of an org unit. `GET /ref-items/{id}/history` returns every period of the names of a reference item.
- `GET /periods-of-service/{id}` and `GET /assignments/{id}` return every period of their resource.
- `GET /people/{id}/history` returns every period of the names, every period of service, and every assignment of a person. `GET /users/{userId}/history` does the same for the person of a user.

Checked by `OrgUnitTreeIT.listsTheWholeTreeOnTwoDates`, `OrgUnitTreeIT.readsTheHistoryOfAUnit`, `MembershipIT.listsTheMembersOfAUnitOnTwoDates`, and `MembershipIT.readsTheHistoryOfAUserWhoLeftAndCameBack`.

### The two forms of a read

The resources with history are read in two forms.

| Resource | An entry of its list | `GET` by its ID | The response of a write | Every period |
|---|---|---|---|---|
| Org unit | The unit on `asOf` | The unit on `asOf` | The unit on one date | `GET /org-units/{id}/history` |
| Reference item | The names of `asOf` | The names of `asOf` | The names of one date | `GET /ref-items/{id}/history` |
| Person | The names of `asOf` | The names of `asOf` | The names of one date | `GET /people/{id}/history` |
| Period of service | Every period of the terms | Every period of the terms | Every period of the terms | Each of these reads |
| Assignment | The details and the terms of `asOf` | Every period of the details | Every period of the details | `GET /assignments/{id}` |

The form follows the question of a caller that has the ID.

Other records name an org unit, a reference item, and a person. An assignment names its org unit and its job title, and a period of service names its person. A caller with such an ID asks what the resource is called on a date. So the read by ID takes `asOf`, and the history is a read of its own.

A period of service and an assignment are periods themselves. What a person has on a date is a question about the person or about the org unit. `GET /people/{id}/assignments`, `GET /users/{userId}/assignments`, `GET /org-units/{id}/members`, and `GET /assignments` answer it. Each entry has the details and the terms of the date. A caller reads a period of service or an assignment by its ID to check it or to change it. A change needs the stored periods around its date. So this read takes no date and returns every period.

- A read of an org unit on a date outside the unit fails with 404 and `org_unit.not_valid_on`. A reference item and a person have no dates of their own, so their read works on every date. A period of service and an assignment are read on any day, also before their start and after their end.
- `GET /periods-of-service` lists whole periods of service. Its `asOf` keeps the ones that hold on the date. Without it, the list has the ones of every date.
- The response of a write of names has the names of its `validFrom`, or of today with none. The date of the response of a write of an org unit depends on the write. The OpenAPI document names it for each one.

Checked by `OrgUnitsIT.readsAUnitOnlyFromItsFirstDate`, `RefItemsIT.aRenameFromADateKeepsTheOldNameForEarlierDates`, `PersonNamePeriodsIT.aRenameFromADateKeepsTheOldNameForEarlierDates`, `PeriodsOfServiceIT.changesTermsForALeaveAReturnAndANewEmploymentType`, `PeriodsOfServiceIT.leavingEndsTheTermsAndTheAssignments`, `AssignmentsIT.changesAJobTitleOnADateAndEndsTheAssignment`, `MembershipIT.listsDescendantsInTreeOrderWithEveryField`, and `ListsIT.listsPeriodsOfServiceAssignmentsAndQualificationsAcrossTheRealm`.

## A change on a date

A change says "from this date, the details are these".
It replaces all details. A missing optional value clears it.
A read of the details is the body of a change. Its `validTo` must be the end of the details on the `validFrom` of the change, because the change keeps that end. Another `validTo` fails with 400 and `invalid.value_fixed`.

Checked by `FixedValuesIT.aPutWithAnotherValueOfAFieldThatOnlyAResponseFillsFailsAndWritesNothing`.

### A change on a future date

The change is stored now and becomes true on its date.
A read before that date still returns the old details.

Checked by `OrgUnitsIT.renamesAUnitOnAnEffectiveDate`.

### A change inside a past period

The change splits the stored period at its date.
The new details last until the next stored change. Later changes stay as they are.

For example, a unit has the name A from 2026-04-01 and the name C from 2027-04-01.
A change to the name B on 2026-10-01 gives A, then B from 2026-10-01, then C from 2027-04-01.

Checked by `OrgUnitsIT.changesInsideAPastPeriodAndCorrectsAFirstDate` and `PeriodsOfServiceIT.changesTermsForALeaveAReturnAndANewEmploymentType`.

### A change on the first date of a stored period

The change replaces the details of that period. No new period is made.
This is how to correct a mistake.

Checked by `OrgUnitsIT.changesInsideAPastPeriodAndCorrectsAFirstDate` and `OrgUnitsIT.movesAUnitAndMakesItARoot`.

### The parent and the places in a change of the details of an org unit

The details and the parent of an org unit change on dates of their own.
`PUT /org-units/{id}` replaces the details from `validFrom`, and `PUT /org-units/{id}/parent` moves the unit.
A read has the parent of its date, and the work location and the cost center that apply on it. The details of the read can start before a move or before a change of a unit above.
So `PUT /org-units/{id}` takes a `parentId`, an `effectiveWorkLocation`, and an `effectiveCostCenter` that the unit has on any date of the details that it replaces. These dates run from `validFrom` to the end of the stored details of that date.
Another value fails with 400 and `invalid.value_fixed`. For a unit with no parent on those dates, such as a root or a rollup unit, `parentId` must be null or left out.

A read gives the parent in the hierarchy of its `hierarchy` parameter, and names that hierarchy in `hierarchy`. `PUT /org-units/{id}` checks `parentId` against the parents in the `hierarchy` of its body, and in the default hierarchy when the body has none. So a read in any hierarchy is a valid body as it is. An example is a branch below a rollup unit, read with `hierarchy=region`. The work location and the cost center that apply always come from the default hierarchy.

Checked by `ReplacedDetailsIT.anotherParentOrPlaceFailsAndWritesNothing` and `ParentHierarchyIT.aChangeOfDetailsChecksTheParentInTheHierarchyOfItsBody`.

## An end

An end says "from this date, this no longer holds".
The rules differ by resource, because the right answer to "what about the stored future" differs.

| Resource | Stored changes on or after the end date | Things that depend on it |
|---|---|---|
| Org unit | The end is rejected | The end is rejected while child units, assignments, or roles over it hold on or after the date |
| Assignment | The end is rejected | Its reporting lines end on the date. Those that would start on it or later are removed |
| Period of service | They are removed | Its terms, its assignments, and its roles over org units end on the date. Those that would start later are removed |
| Reporting line | A line has no changes | It ends when its assignment or its period of service ends |
| Role over an org unit | A role has no changes | It ends when its period of service ends |

An org unit and an assignment reject the end, so that a planned change is not lost by accident.
A period of service removes the stored future, because a person who leaves has no future terms.

The end of each of the five resources can move earlier or later.
`DELETE .../end` removes it.

- An earlier end of an org unit needs the same as a first end. The parents that ended with it end on the new date.
- A later end of an org unit, or no end, lengthens its last details and the parents that ended with it. Each parent must exist on the new dates.
- The end of an org unit that other units follow after a merger or a split does not move. It fails with `org_unit.has_successors`.
- The end of a period of service that another one continues, as after a transfer, does not move past the start of that one. A later end and `DELETE .../end` then fail with `period_of_service.continues_holds`. An end on that start or before it is fine, and so is a gap. The import has the same rule.
- A later end of a primary assignment, or no end, must not reach another primary assignment of the period of service. It fails with `assignment.primary_exists`. So after a move of a primary assignment, the old one cannot hold on beside the new one. An assignment that is not primary can, because a person may hold two posts.
- An earlier end of a period of service removes every assignment of it that would start on the end or later, also one that ends on the start of another assignment of the person. A transfer, a merger, and the import do the same.
- With no end of its own, a reporting line lasts as long as its assignment, and a role over an org unit as long as its period of service. So `DELETE .../end` gives them that end.
- A later end of a reporting line, or no end, keeps the rules of a new line. The line stays inside its assignment, or the write fails with `reporting_line.outside_assignment`. A solid line must not reach another solid line of the assignment, or the write fails with `reporting_line.solid_exists`.
- A later end of a role over an org unit, or no end, keeps the rules of a new role. The role stays inside its period of service and inside the life of its org unit, or the write fails with `unit_role.outside_period_of_service` or `unit_role.org_unit_not_valid`. It must not reach the same role of the period of service over the unit, or the write fails with `unit_role.overlap`.

Checked by `EndRemovalsIT`, `MovedEndsIT`, and `EndedOnStartIT.aMoveBeforeALaterAssignmentGivesThatOneTheNewAssignment`.

## A delete and an end

`DELETE /org-units/{id}`, `DELETE /periods-of-service/{id}`, and `DELETE /assignments/{id}` remove a resource with every period of it.
A read of a past date then finds nothing, as if the resource had never been there.
An end keeps the past. A read of a date before the end still finds the resource.

| | End | Delete |
|---|---|---|
| Path | `PUT .../end` | `DELETE` on the resource |
| The past | Stays readable | Gone |
| When it works | The rules of an end above | Only when nothing refers to the resource |
| Use | A department that closes, a person who leaves, a move to another unit | A resource that should never have been stored, such as a test or a typo |

- A delete works only when nothing refers to the resource. Otherwise it fails with `org_unit.in_use`, `period_of_service.in_use`, or `assignment.in_use`, and `uses` names what refers to it.
- An org unit must have had no children, and no assignment, period of service, role, change order, or succession may name it. It must have no link to a Keycloak organization.
- A period of service must have no assignment and no role over an org unit, and no period of service may continue it.
- An assignment must have no reporting line.
- The IDs that other systems have for the resource go with it. The entry of a resource stands for the changes of its IDs, so the delete adds no entry of each ID. A write of an ID, such as `PUT /external-ids` or `DELETE /external-ids`, records `UPDATE` of its resource.
- The change log keeps every entry of the resource, and gets one for the delete. A product that copied the resource learns of it there.

Checked by `RemovalsIT.aResourceMadeByMistakeGoesWhenNothingRefersToIt`.

Checked by `OrgUnitsIT.endsALeafAndKeepsItsHistory`, `OrgUnitsIT.rejectsABadEnd`, `AssignmentsIT.anOrgUnitWithAssignmentsCannotEndBeforeThem`, `AssignmentsIT.changesAJobTitleOnADateAndEndsTheAssignment`, and `PeriodsOfServiceIT.leavingEndsTheTermsAndTheAssignments`.

## Managers and reports

A reporting line links an assignment to a manager for a period.
A solid line is the main manager. An assignment has at most one at a time.
A dotted line is a further manager, for example of a project.

When an assignment has no solid line on a date, the manager is derived from the tree.

- A member reports to the head of the org unit.
- A head reports to the head of the nearest unit above that has one.
- A member of a unit with no head does the same.
- Two heads of one unit are not each other's managers.
- An assignment in a lateral unit gets no derived manager, and the head of a lateral unit is nobody's derived manager. A stored line still works.
- A rollup unit has no parent in the default hierarchy, so its head gets no derived manager. Its head is the derived manager of its other members.

A head can be away, and another person can stand in.

- A head is absent on a date when the terms of the period of service have the status `ON_LEAVE` or `SUSPENDED`. An absent head is nobody's derived manager, and reports to the head above.
- An acting head is an assignment with `head=true` and an assignment kind with the mark `actingHead`. The mark goes on the kind, not on a job title. A title such as "deputy manager" means different things in different places.
- The heads of a unit are its present acting heads. When there is none, they are its present heads. When there is none either, the unit has no head on that date.
- So an acting head leads while its assignment holds, also when the status of the head stays `ACTIVE`, for example during a sick leave that is not a status of the period of service. The other heads report to the head above.
- Stored lines do not change. A line to a manager on leave stays.

These rules cover a head who is away for long, with a leave of the period of service or an acting head with dates. A short absence, such as a holiday or a business trip, changes no data. The approval workflow of the application handles it, for example with a delegate.

`GET /people/{id}/managers` and `GET /people/{id}/reports` use these rules.
Each entry says whether it is stored or derived.

Checked by `ReportingLinesIT.derivesManagersAndReportsFromTheHeadsOfTheTree`, `ReportingLinesIT.storedLinesChangeTheAnswerFromTheirDate`, `ReportingLinesIT.anActingHeadLeadsTheUnitWhileItHolds`, and `ReportingLinesIT.theHeadOfARollupUnitLeadsItsMembersAndHasNoManagerAbove`.

## Rules that hold on every date

- An org unit has one set of details and at most one parent in a hierarchy.
- A parent exists on every date of its child.
- No unit is below itself.
- A rollup unit has no parent and no child in the default hierarchy.
- A period of service has one set of terms, with no gaps.
- An assignment lies inside its period of service and inside the life of its org unit.
- A period of service has at most one primary assignment.

The application checks these rules on every write.
A restore checks them too, before it writes.
On PostgreSQL the database checks the overlap rules again.

Checked by `OrgUnitsIT.rejectsAMoveBelowItselfAndOtherBadMoves`, `RollupUnitsIT.aRollupUnitGetsNoParentOrChildInTheDefaultHierarchy`, `AssignmentsIT.rejectsBadRequests`, `AssignmentsIT.aPeriodOfServiceHasOnePrimaryAssignmentAtATime`, and `SchemaIT`.

## Many changes on one date

`POST /reorganizations` applies many org unit changes on one date in one transaction.
When one step fails, nothing is written.
Each operation reads only its own fields. A step that gives another field fails with `reorganization.field_unused` before any step runs, so no value is dropped with no word.
A step that names its unit by `id` and by `unitRef`, or its parent by `parentId` and by `parentRef`, fails with `invalid.twice` before any step runs too.

Checked by `ReorganizationIT.appliesAReorganizationUnderAChangeOrder`, `ReorganizationIT.aFailedStepWritesNothing`, `UnusedFieldsIT.aReorganizationStepWithAFieldThatItsOperationDoesNotReadFailsAndWritesNothing`, and `TwoWaysIT.aStepThatNamesItsUnitOrItsParentByIdAndByRefFailsAndWritesNothing`.

### A merger and a split

The step `succeed` ends an org unit on the date and records the units that follow it.
It names those units in `successorIds`, or in `successorRefs` for units that an earlier step of the same request creates.

- One unit that follows is a succession. A split names several.
- A merger is a step for each old unit, and each names the same new unit.
- The kind is not stored. The links already say it.
- Each unit that follows must exist on the date.
- The old unit ends the same way as with the step `end`. The units below it and the people in it must move first.
- `GET /org-units/{id}/succession` lists the units before a unit and the units after it. A report across a reorganization follows a unit with it.
- The change log has two entries for the old unit. One has the path `.../end`, and one has the path `.../succession`.

An end cannot be taken back, so a link never points to a unit that exists again.

Checked by `ReorganizationIT.aMergerLinksTheOldUnitsToTheNewOne`.

## A move to another org unit

An assignment never changes its org unit. A move is the end of one assignment and the start of another.
`POST /assignments/{id}/move` does both in one write.

- The new assignment starts on the date that the old one ends on, so the person is in one place on every date.
- It lasts as long as the old one would have. Its `endedOnStart` lists the old one, as the next section says.
- It keeps the occupation, the kind, the primary flag, the allocation, and the attributes. It keeps the job title unless the request gives one.
- The head flag, the display order, the work location, and the cost center belong to the old org unit, so they are not kept. The request can give a new work location and cost center. Without them, the new assignment takes the ones of its org unit.
- The reporting lines of the old assignment end with it. The new assignment gets its manager from the head of its org unit, until a line is stored.
- A change of the old assignment that is stored for the date or later rejects the move.

Checked by `AssignmentsIT.aMoveTakesAPersonToAnotherOrgUnitInOneWrite`.

## The assignments that end on the start of another

A read of an assignment has `endedOnStart`. It lists the assignments of the same person whose `validTo` is the `validFrom` of this one, and that have the same primary flag on their last day as this one on its first day.
Each entry has `assignmentId`, `orgUnitId`, and `primary`.

- Every period of service of the person counts. So the copy of a transfer or a merger lists the assignment that it copies.
- All of them are in the list, by `assignmentId`. Two posts can end and start on one day with no tie between them, so the list states only the dates. fuhito does not pick one.
- A gap gives none. A leave does not end an assignment, so a return to another unit is a move with no gap. A gap is a rehire, which is no move.
- The list is missing when there is none.
- A read works it out from the other assignments each time, and nothing stores it. So no write can leave a list that names the wrong assignment. A move of an assignment that ends on the start of a later one gives the later one the new assignment.
- The REST reads of assignments have it, also every list of them, such as `GET /assignments`, the members of an org unit, and the history of a person. A list reads it for all its entries with one query. The CSV export and the realm export do not have it.
- A create takes a read as its body, and may leave the list out. A list that differs from the one that the new assignment gets fails with 400 and `invalid.value_fixed`, and writes nothing.
- A change of the dates or of the primary flag of one assignment can change the list of another. Its create and its delete can too. The other one then gets a new version and a propagated change, so a client that holds an old read of it gets 409. See "The assignments whose `endedOnStart` a write changes" in [keycloak-integration.md](keycloak-integration.md).

Checked by `EndedOnStartIT` and `EndedOnStartChangesIT`.

## A promotion

A change of terms and a change of the details of an assignment each replace all values.
`POST /periods-of-service/{id}/promotion` is for the common case that only the grade, the job title, or the head flag changes.

- The request has `validFrom`, and `grade`, `jobTitle`, or `head`, or several of them.
- The grade goes to the terms of the period of service. The job title and the head flag go to one assignment.
- That assignment is the one that `assignmentId` names. With none, it is the primary assignment of the period of service on the date.
- `assignmentId` names an assignment of the period of service that holds on the date. Another ID fails with `period_of_service.assignment_not_on`.
- A request that gives `assignmentId` with no `jobTitle` and no `head` fails with `period_of_service.promotion_assignment_unused`. The promotion would not read the assignment.
- Every value that the request does not name stays as it is on the date.
- Both writes are one transaction. When one fails, nothing is written.
- The change log has one entry for the period of service with the path `.../promotion`, and one for the assignment.

Checked by `StaffIT.promotesAPersonInOneWrite` and `UnusedFieldsIT.aPromotionWithAnAssignmentAndNoJobTitleOrHeadFailsAndWritesNothing`.

## A leave and a return

A leave of absence is the status `ON_LEAVE` in the terms of a period of service.
Two operations change only that status, and keep every other value of the terms.

- `POST /periods-of-service/{id}/leave` has `validFrom`. The person is on leave from that date.
- The leave can have a `reason`. It is the code of a reference item of the kind `LEAVE_REASON`.
- With `validTo`, the status of before the leave comes back on that date, in the same write. Leave it out when the end is not known yet.
- `POST /periods-of-service/{id}/return` has `validFrom`. The person is active from that date, with no leave reason. A return that was stored for a later date stays, and changes nothing more.
- Only terms with the status `ON_LEAVE` can have a leave reason. Other terms with one fail with `period_of_service.leave_reason_not_on_leave`. This holds for `PUT /periods-of-service/{id}/terms` and the import too.
- A leave fails with `period_of_service.already_on_leave` when the person is on leave on the date.
- A leave fails with `period_of_service.terms_change_stored` when a change of terms is stored for a later date. The leave would end there without a word.
- A return fails with `period_of_service.not_on_leave` when the person is not on leave on the date.

An acting head is not part of these operations.

Checked by `StaffIT.aLeaveAndAReturnChangeOnlyTheStatus`.

## A person who comes back

A person who left has a period of service with an end. A return is a new period of service of the same person.
`POST /staff` starts it and adds its first assignment in one write. It takes `personId`, or `userId` for a person with a Keycloak user. It also takes both when they name the same person, so the two IDs of a read of the old period of service work.

- The old period of service and its assignments stay as they are. `GET /users/{userId}/history` and `GET /people/{id}/history` list both periods of service.
- The new period of service can have the staff number of the old one. It then joins the employment of the old one, and `GET /employments/{id}` lists both periods of service. Another person cannot take the number at the same employer.
- A new staff number starts another employment of the person. The old employment keeps the old number, so the old period of service keeps it too.
- A new period of service with no staff number starts an employment of its own.
- The new period of service starts on the end of the old one or later. One that shares a date with it fails with `period_of_service.overlap`.
- The new period of service does not name the old one in `continuesPeriodOfServiceId`. That field is for a transfer with no gap, where the years of service go on.

Checked by `PeriodsOfServiceIT`, `MembershipIT`, and `TwoWaysIT.aPersonOrAManagerByBothIdsOfOnePersonWorks`.

## The change log and change orders

Every successful write adds one entry to the change log.
A write that changes other records too adds one entry for each of them, with the same user and change order. An example is an end of a period of service, which ends or removes its assignments, its roles over org units, and their reporting lines. See "Other records that a write changes" in [keycloak-integration.md](keycloak-integration.md).
An entry says who wrote, when, which resource, which operation, and which change order.
It does not keep the state of the resource. A reader that needs the state reads the resource again.
A write with the query parameter `changeOrder` belongs to that change order.
The change order has the approver and the effective date.

A read can give a value that comes from another resource or from Keycloak, such as the link of an org unit to a Keycloak organization, the user of the person of a period of service, the name of a person from its Keycloak user in the order of the realm, or the work location that an assignment takes from its org unit.
When such a value changes, the read of a resource changes although nobody wrote it.
That resource gets a new version and an entry of the kind `PROPAGATED`, with no user and with the cause.
The entry of the write stays as it is. See "Propagated changes" in [keycloak-integration.md](keycloak-integration.md).

So these two reads answer who approved a change.

- `GET /change-log?resourceType=&resourceId=&kind=WRITE` lists the writes to one resource. Each entry has the ID of its change order.
- `GET /change-orders/{id}/changes` lists the writes of one change order. A propagated change that such a write caused has the change order too, so the list has it as well.

### What a change order says

The extension does not verify the approver.

- The approver and the requester are what the writer of the change order says. The extension checks only that the realm has the users. It does not ask them.
- A caller with `fuhito-manage` can store a change order, and can name any stored change order in the `changeOrder` of a write.
- So an entry of the change log says which change order its writer named. It is no proof that the approver approved that write.
- An application that needs such a proof keeps the approval in its own workflow, and lets only that workflow write. It can store the reference of the approval in `externalReference`.

A change order can be for one org unit.

- `orgUnitId` names the org unit. A change order without it is for the whole realm.
- The org unit must exist in the realm. If not, the write fails with 400 and `change_order.org_unit_unknown`.
- A client can write the change order only when it may write for the org unit. See [The org units that a client may read and write](keycloak-integration.md#the-org-units-that-a-client-may-read-and-write).
- The org unit does not limit the writes that name the change order.
- An org unit that a change order names cannot be deleted.

A change order that is in use keeps the values that others rely on.

- A change order is in use once it is announced, or once an entry of the change log names it.
- From then on its `effectiveDate`, its `approverUserId`, and its `requesterUserId` do not change. A `PUT` or a row of an import with another value fails with 409 and `change_order.value_fixed`. The error names the `id` and the `field`.
- The other values still change, also the org unit, so a typing mistake in the title or the note can be corrected.
- A restore is the one exception. It stores a change order as its export has it.
- A change order keeps the ID of a user that Keycloak removed. A write that leaves that ID as it is does not fail.

### Announcing a change order

A planned transfer is often secret until a set day. That day is not the effective date.
A change order has `announcedAt` and `announcedByUserId` for it. They are absent until someone records the announcement.

- `POST /change-orders/{id}/announce` sets `announcedAt` to now and `announcedByUserId` to the caller.
- No other write sets them or takes them back, and no request can set a time in the future. A second call fails with `change_order.already_announced`.
- A restore is the one exception. It sets them as its export has them, as it sets `createdAt`. So a restore of an export from before the announcement takes the announcement back. A restore needs the role `fuhito-restore`, which `fuhito-manage` does not give. See "Export and restore" in [import.md](import.md).
- It is a fact and not a planned date, on purpose. With a planned date, an announcement that was put off and not corrected would show the plan on the old date. With a fact, a step that someone forgot keeps the plan hidden. An application that announces on a set day calls the operation on that day.
- The extension hides nothing with these fields. The callers of the API are trusted services, and the application that shows the data decides who may see what.

An application can hide planned changes like this.
Each entry of the change log has the ID of its change order. A row is hidden when it starts in the future and its change order has no `announcedAt`.

### Following the changes

Each entry has a `sequence`. It is the position of the entry in the change log of its realm, counted from 1.

`GET /change-log?after={sequence}&max=` lists the writes to every resource and the propagated changes after that number, oldest first.
So another system can ask what changed since its last read.

1. Read with `after=0`, or with no `after`.
2. For each entry, read the resource again to get its state. A deleted resource answers 404. Keep the `sequence` of the last entry.
3. Read again with `after` set to that number. A read with fewer entries than `max` has reached the end.

`max` is 100 by default, and takes a number from 0 to 1000. `after` takes a number from 0. A number outside these limits fails with 400 and `invalid.out_of_range`, as on every list. `resourceType`, `resourceId`, and `kind` narrow the list, each alone or together.

The entries of a realm become readable in the order of their numbers.
So a reader that goes on after the last number it saw misses no entry.
For this, the writes to one realm record their entries one after another.

Each realm gives the numbers with no gaps.
The entries of writes are kept for good. A propagated change is removed after the days that the realm keeps it, 90 by default. Then the numbers have gaps.
A reader that saw a number before a removed propagated change would miss it. So a read with `after` from 1 up to the number of the last removed one fails with 410 and `change_log.cursor_expired`.
The error has the number to go on after in `keptAfter`.
Such a reader reads every resource again, and then follows the log after `keptAfter`.

- A read with no `after` or with `after=0` starts at the first entry that is kept, and never fails like this. A new reader reads every resource anyway.
- A read with `kind=WRITE` never fails like this, because it leaves the propagated changes out.
- A number that no entry ever had, because it is larger than the last number of the realm, fails with 400 and `invalid.out_of_range`. `max` in the error is the last number. Such a number comes from another realm, or from a realm that was removed and made again. So the reader reads everything again too.
- The numbers that tell the two cases apart are kept with the counter of the log. A read takes them after it reads the entries. So a removal that ends during the read fails the read, and no read leaves out a removed entry without an error.

An entry holds only IDs, so a mask and an erase do not change or remove earlier entries.
The erase adds one entry of the type `FUHITO_PERSON_DATA` with the operation `DELETE`. Its resource ID is the ID of the person.
It stands for every row that the erase removed, also the reporting lines where the person is the manager. A reader can use it to remove its own copy of those rows.
A mask adds an entry of the same type with the operation `UPDATE`. A reader can use it to clear the personal data in its own copy.
Taking a mask away adds one more such entry. The entry has no state, so a read of the person tells whether the mask holds.

Checked by `ChangeLogIT.followsEveryWriteOfTheRealmAfterASequenceNumber`, `ChangeLogIT.eachRealmCountsItsOwnWritesFromOneWithoutGapsUnderParallelWrites`, `ChangeLogIT.anEntryHasNoStateOfTheResource`, `UserRemovalIT.aMaskAndAnEraseKeepTheEarlierEntriesAndAddTheirOwn`, `PropagatedChangesIT`, `LinkedUserChangesIT`, `UserNameChangesIT`, `NameOrderChangesIT`, `EndedRecordsIT`, `EffectivePlacesIT`, and `ChangeLogServiceTest`.

### Learning when a dated change takes effect

A change with a future date is in the change log on the day it is stored.
Nothing is written on the day it takes effect. So the change log alone does not tell that a person moves today.

`GET /effective-changes?from=&to=` lists the resources with a period that starts or ends in a range of dates.
An entry has the date, the type of the resource, its ID, and its path. It says that something about the resource starts, changes, or ends on that date.
Read the resource with `asOf` to see what.

- `from` is today by default, in the time zone of the realm. `to` is the day after `from` by default. The range does not include `to`.
- The resources are org units, periods of service, assignments, reporting lines, roles over org units, qualifications, reference items, and people. A new parent of an org unit counts as a change of the org unit. A reference item and a person are listed on the date that their names start or change.
- The entries come from the rows as they are now. A change that was removed before its date is not listed, and a change that was moved is listed on its new date.
- A resource comes once for each date, also when several of its details change on that date.
- The list is read in pages with `first` and `max`.

So a system can ask once a day what takes effect today. After a stop, it asks for the days that it missed.
An org unit with its own time zone starts its day at another moment than the realm. A system that needs that moment asks for the date of that unit.

Checked by `EffectiveChangesIT`.

Entries are only added. A correction of a mistake adds a new entry and keeps the old one.
So the log shows who changed which resource and when, even after the rows were corrected.
It does not keep the values from before a correction. Only the corrected values stay.

The application does not compare the dates of a write with the effective date of its change order.
The client keeps them the same.

Checked by `ChangeLogIT.listsTheWritesOfAChangeOrderInTheOrderTheyHappened` and `ChangeLogIT.listsTheWritesToOneResourceWithAndWithoutAChangeOrder`.

## What is removed for good

- Removal of a realm removes all its rows and its change log.
- `DELETE /people/{id}/data` erases everything about one person. The change log keeps its entries, which hold only IDs.
- A propagated change in the change log goes after the days that the realm keeps it. The entries of writes stay.

Removal of a user from Keycloak removes nothing that held.
It ends the open period of service of the user on that day, and the history stays readable.

Checked by `RealmRemovalIT`, `UserRemovalIT.removingAUserKeepsTheirHistoryAndEndsWhatIsOpen`, and `UserRemovalIT.erasingAUserRemovesEverythingAboutThemAndNothingElse`.
