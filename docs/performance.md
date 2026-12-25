# Performance

This document has the numbers of a run with a large realm, and says how to repeat it.
The numbers show which reads grow with the size of a realm. They are not a promise, because they depend on the machine.

## How to measure

`scripts/bench/run.sh` starts PostgreSQL and Keycloak with the extension in Docker, fills one realm, and measures the reads. Then it measures three new work locations of org units, the fill and the clear of an attribute, and the change of the order of names, as the sections below say.
It needs Docker, curl, and jq. Run it from the root of the project. It is not a check of CI.

`scripts/bench/seed.sql` fills the realm with SQL, because the API would take too long for this many rows.
`PEOPLE` and `UNITS` set the size. The defaults are the size of the table below.

| What | Rows |
|---|---|
| Org units, in four levels below one company | 5,001 |
| Versions of org units | 6,001 |
| People, each with one period of service | 50,000 |
| Assignment rows. Three people in ten moved once | 65,000 |
| Entries of the change log | 200,000 |

The database writes the plan of every statement that takes 20 ms or more to its log.
So a slow read can be looked at with `docker logs fuhito-bench-pg`.
The database also loads `pg_stat_statements`, which counts the statements of a run.
`JAR` names a jar that is built already, as a path from the root of the project. Then the script does not build one.

## Results

Run on 2026-11-15 at commit `4346339`, with Keycloak 26.8.2 and PostgreSQL 18, on a laptop with an Apple M4 Pro and 48 GB of memory.
Each number is the best of five requests, measured by curl on the same machine.

| Read | Path | ms |
|---|---|---|
| Org units, first page | `/org-units?max=100` | 82 |
| Org units, last page | `/org-units?first=4900&max=100` | 95 |
| Roots | `/org-units?roots=true` | 6 |
| Legal entities | `/org-units?unitCategory=LEGAL_ENTITY` | 6 |
| One org unit | `/org-units/u-4321` | 5 |
| Children of a division | `/org-units/u-1/children` | 5 |
| Subtree of the company, first page | `/org-units/u-0/subtree?max=100` | 81 |
| Subtree of a division, 111 units | `/org-units/u-1/subtree?max=1000` | 8 |
| Path of a team | `/org-units/u-4321/path` | 5 |
| Members of a team | `/org-units/u-4321/members` | 9 |
| Members below the company, first page | `/org-units/u-0/members?includeDescendants=true&max=100` | 128 |
| Members below the company, page 400 | `/org-units/u-0/members?includeDescendants=true&first=40000&max=100` | 303 |
| Members below a division, 1,000 people | `/org-units/u-1/members?includeDescendants=true&max=1000` | 68 |
| People, first page | `/people?max=100` | 3 |
| People, page 490 | `/people?first=49000&max=100` | 9 |
| Assignments of a person, with the path | `/people/p-12345/assignments?includePath=true` | 12 |
| History of a person | `/people/p-12345/history` | 6 |
| Managers of a person | `/people/p-12345/managers` | 6 |
| Reports of the head of the company | `/people/p-0/reports?max=100` | 6 |
| Reports of the head of a division | `/people/p-1/reports?max=1000` | 4 |
| Change log, 1,000 entries from the start | `/change-log?max=1000` | 9 |
| Change log, 1,000 entries from the middle | `/change-log?after=100000&max=1000` | 7 |
| Change log of one resource | `/change-log?resourceType=FUHITO_ASSIGNMENT&resourceId=a-777` | 4 |
| Effective changes of one day | `/effective-changes?from=2024-04-01` | 18 |
| Effective changes of five years, first 1,000 | `/effective-changes?from=2020-01-01&to=2026-01-01&max=1000` | 234 |

### After the indexes on the realm and the dates

The tables of periods of service, terms, assignments, qualifications, and reporting lines got an index on the realm and `VALID_FROM`, and one on the realm and `VALID_TO`.
The same run then gave these numbers. The other reads did not change.

| Read | Before in ms | After in ms |
|---|---|---|
| Effective changes of one day | 18 | 11 |
| Effective changes of five years, first 1,000 | 234 | 46 |

Later, the end of the versions of org units, and both dates of the links of org units and of the unit roles, got such an index too.
Before, this read went through the links and the unit roles of every realm, so it grew with the other realms of the server.
Measured on 2026-12-08 on top of commit `fc0d86e0`, with the realm of the first table, a realm of 1,000 people and 601 org units, and nine more realms of 20,000 people and 20,001 org units each. Every period of service had one unit role. Each number is the median of eight requests after eight others.

| Read | Realm | Before in ms | After in ms |
|---|---|---|---|
| Effective changes of a day with no change | 1,000 people | 38 | 3 |
| Effective changes of a day with no change | 50,000 people | 37 | 3 |
| Effective changes of a day on which 15,000 people moved | 50,000 people | 111 | 34 |
| Effective changes of six years, first 100 | 50,000 people | 421 | 70 |
| Count of the effective changes of six years | 50,000 people | 442 | 76 |

The indexes of the starts are on `REALM_ID || ''`, as the ones of the export are. Many reads of links and unit roles name the realm and a start, and none of them can take these indexes while the statistics are old.

## A realm ten times as large

`PEOPLE=500000 UNITS=50000 scripts/bench/run.sh` fills a realm with 50,001 org units, 500,000 people, 650,000 assignment rows, and 2,000,000 entries of the change log.
Run on 2026-11-15 at commit `cd203c4`, on the same machine.

The reads about one org unit, one person, one team, or one page of the change log stayed between 3 and 10 ms. These grew.

| Read | ms | ms with the two indexes below |
|---|---|---|
| Org units, first page | 1,255 | 333 |
| Subtree of the company, first page | 1,245 | 342 |
| Subtree of a division, 1,000 units | 28 | 17 |
| Members below the company, first page | 1,525 | 595 |
| Members below the company, page 4,000 | 3,060 | 3,006 |
| Members below a division, 1,000 people | 126 | 82 |
| People, page 4,990 | 60 | not measured again |
| Effective changes of a day on which 150,000 people moved | 202 | 67 |

The plan of the tree walk showed where the time went. For each org unit, the walk looked up the version of the date through the exclusion constraint, which is a GiST index. That took about a second for 50,000 org units.
So the versions got a plain index on the org unit and `VALID_FROM`, and the parent links got one on the hierarchy, the child, and `VALID_FROM`.

What is still slow at this size, and why.

- The whole tree costs about 330 ms for each page. The database walks all 50,000 org units and orders them before it cuts the page.
- The members below the whole company cost about 600 ms for the first page, and 3 seconds for a late page. The database orders all 500,000 assignments by the place of their org unit in the tree, and then counts past the skipped rows.

A reader of a late page pays for all pages before it. A cursor that says "go on after this row" would make every page cost as much as the first one.

## What changed after these runs

- The read of the whole tree, `GET /org-units` with every org unit, is gone. `GET /org-units` now lists the roots. The rows "Org units, first page" and "Org units, last page" of the table above are from before that, and the script no longer measures them. A subtree of a root still walks the whole tree.
- Later, `GET /org-units` lists every org unit again, with `roots=true` for the roots. The list is in the order of siblings, not in tree order, so it does not walk the tree. The script measures its first page and its last page again. The rows above are still from the tree order.
- The two plain indexes were dropped later. The unique keys `UK_FUHITO_ORG_UNIT_VERSION_FROM` and `UK_FUHITO_ORG_UNIT_LINK_FROM` have the same columns, and they are B-tree indexes too. A run with 50,001 org units and 500,000 people before and after the drop gave the same times within 5% for every read. The unique key of the versions took the 1.5 million lookups that the plain index had served. The plain index of the links had served none.
- The number 333 ms for the whole tree with the two indexes does not hold in general. In a second run the planner still chose the GiST index of the exclusion constraint, and the read took 1.2 seconds. It chose the plain index only after the index was built again. Which one it takes depends on the sizes of the two indexes. The section below has the walk that was meant not to depend on that choice.
- Later, the GiST index of the exclusion constraint got the condition `daterange(VALID_FROM, VALID_TO) IS NOT NULL`. PostgreSQL takes an index with a condition only for a read whose own conditions make it true, and no read names that range. So every lookup of the versions of an org unit takes `UK_FUHITO_ORG_UNIT_VERSION_FROM`, with old and with fresh statistics, and the choice no longer depends on the sizes. A range is never null, so the constraint still covers every row. The condition `ID IS NOT NULL` of the GiST index of the terms of periods of service would not do here. The names join the versions by the ID, and that join makes it true.
- Later, the GiST index of the exclusion constraint on the links got the same condition. With fresh statistics, PostgreSQL took it for every lookup of the parent of an org unit, also in each step of a walk up. With a tree of 5,000 org units in a new realm, the members below the root of a second hierarchy by a work location took 1,151 ms with the GiST index and 214 ms with `UK_FUHITO_ORG_UNIT_LINK_FROM`. Now the unique key serves every lookup of links by the hierarchy and the child. A read of the links by the child alone, such as the history of an org unit, takes the unique key with a skip scan, which PostgreSQL has since version 18, or reads the table.
- Later, the versions got the index `IDX_FUHITO_ORG_UNIT_VERSION_TYPE` on the unit type. The search for the legal entities, the row "Legal entities" of the table above, reads the IDs of the unit types that mark one, and then finds their versions by these IDs. It leaves the realm of the versions out. Before, it read every version of the realm on the date. While the statistics did not know a new realm, PostgreSQL made that a nested loop that also read every org unit for each version. An import of 5,000 people right after 5,000 org units runs this search once, and there it took up to 7.9 seconds. Now it takes the new index with old and with fresh statistics.
- Later, the read of the children of an org unit, the row "Children of a division" of the table above, starts from the links of the parent. A sub-select gives the hierarchy, so PostgreSQL does not know it when it plans. While the statistics did not know a new realm, its default hierarchy looked like it had no links. Then PostgreSQL read every link of the hierarchy with `UK_FUHITO_ORG_UNIT_LINK_FROM`, and kept the ones of the parent. With a tree of 5,000 org units in a new realm, the page of 10 children took 0.551 ms that way and 0.086 ms with `IDX_FUHITO_ORG_UNIT_LINK_PARENT`. The versions of the children are found by their units alone, so no index of the realm can serve them.
- Later, two more reads find the versions of some org units by their units alone. One reads some units with their parents. The writes of memberships, of unit roles and of periods of service with a legal entity run it for one unit. The other reads the versions of a page of org units for an export. Both also named the realm, so while the statistics did not know a new realm, PostgreSQL took `IDX_FUHITO_ORG_UNIT_VERSION_REALM` and read every version of the realm. With a tree of 5,000 org units in a new realm, the read of one unit now takes `UK_FUHITO_ORG_UNIT_VERSION_FROM` with old and with fresh statistics. With old statistics it took 0.012 ms in place of 0.283. In that run the statistics knew only 20 rows, so PostgreSQL thought the tables smaller than they were. The read of 10 units then read every org unit, and a page of 100 read every version. They took 0.232 and 0.283 ms in place of 0.379 and 0.364. When the statistics knew 2,000 rows, both took the unique key.
- Later, the search for the roots, the row "Roots" of the table above, finds the hierarchy of its check of the parent with a sub-select. While the statistics did not know a new realm, they made the links of the hierarchy look like one row. PostgreSQL then read every link of the hierarchy by `UK_FUHITO_ORG_UNIT_LINK_FROM` for each version of the realm, and the first page of the roots of 5,000 org units took 1.5 seconds. PostgreSQL does not know the value of the sub-select when it plans. So it now looks up the parent of each version by the hierarchy and the child, and the page takes 33 ms. With fresh statistics it still joins the links with a hash. The page then takes 2.7 ms instead of 1.1 ms, because PostgreSQL expects more roots and joins the names with a hash too. With 50,000 org units and fresh statistics, the page took 41 ms instead of 15 ms. The shape of the walks up, a sub-select of the parent for each version, took 12 ms with old statistics, but 176 ms for that page with fresh statistics.
- Later, each list of an export got an index on `REALM_ID || ''` and the ID, such as `IDX_FUHITO_PERSON_EXPORT`. A page of a list reads the rows of the realm in the order of the ID. While the statistics did not know a new realm, PostgreSQL took an index that starts with the realm for each page, or read the table, and sorted every row of the realm. With 50,000 people in a new realm, the 501 pages of the people took 6.6 seconds in all, and the pages of the assignments 36 seconds. With the index they take 13 ms and 13 ms, and with fresh statistics 12 ms and 11 ms. Only the pages compare `REALM_ID || ''`, so no other read takes these indexes. With an index on the plain realm and the ID, the reads of a person by the user, of a period of service by the staff number, of an org unit by its organization and of the reference items of a kind took it while the statistics were old, and each read every row of the realm. The page of assignments reads their versions, one row for each assignment, in place of the distinct IDs of their rows. The erasures already had `UK_FUHITO_ERASURE_PERSON` on the realm and the person. Each index costs about 3 to 4 µs more for each row that an insert writes.

## The walk down a subtree

Three ways to find the version of each org unit in the walk were measured, with 50,001 org units and 500,000 people.

| Read | Lookup by org unit and dates | Dates filtered once, then joined | Latest version, then by ID |
|---|---|---|---|
| Subtree of the company, first page | 1,245 | 237 | 424 |
| Subtree of a division, 1,000 units | 28 | 57 | 39 |
| Members below the company, first page | 1,525 | 494 | 763 |
| Members below a division, 1,000 people | 126 | 153 | 121 |

- The first column is the walk of before. The database served the lookup with the GiST index of the exclusion constraint. With the plain index it took 333 ms for the company, but nothing made the database take that one.
- The second filters the versions and the links of the date once and joins them in each step. It is the fastest for the whole company. But it reads every org unit of the realm also for a small subtree.
- The third finds the latest version that started, and then reads it by its ID. The cost follows the size of the subtree.

The extension uses the third. A subtree of a part of the organization is the usual read, and a read of the whole company is rare.

The third was meant to keep the database off the GiST index, because only a plain index gives the latest version without a sort. But the GiST index could still serve the first lookup, with a sort for each org unit, and PostgreSQL took it in some databases. With a tree of 5,000 org units in a new realm, the first page took 154 ms with the GiST index and 58 ms with the plain index. Since the GiST index has its condition, the plain index serves this lookup in every database.

## Late pages with a cursor

The list of people and the members of an org unit give a cursor for the next page in the header `Link`.
Measured with 50,001 org units and 500,000 people.

| Read | With `first` in ms | With the cursor in ms |
|---|---|---|
| People, the page after 499,000 people | 60 | 3 |
| Members below the company, the page after 400,000 members | 3,300 | 731 |
| Members below the company, the first page | 820 | the same read |

With the cursor, a late page of the members costs as much as the first page. It does not get cheaper than that, because every page still walks the tree below the org unit.

## A page of a list on a server with many realms

The lists of people, periods of service, assignments, unit roles, and qualifications are in the order of the ID. The IDs of all realms are mixed in that order. Before, PostgreSQL often read the rows of every realm in that order and kept the ones of the realm. So the last page of a realm of 1,000 people cost as much as the last page of the largest realm of the server.
Measured on 2026-12-08 on top of commit `a24651d6`, with the twelve realms of "The search of people by a text" below. The IDs of the rows were random, as the extension makes them. The largest realm was read first, because PostgreSQL then keeps one plan for all realms. Each number is the median of eight requests for 100 rows after eight others. Each cell has the ms before and after.

| Read | 1,000 people | 20,000 people | 50,000 people | 500,000 people |
|---|---|---|---|---|
| People, first page | 27, 3 | 8, 3 | 7, 3 | 7, 4 |
| People, last page | 234, 3 | 237, 6 | 237, 12 | 262, 162 |
| Periods of service, first page | 39, 4 | 8, 4 | 7, 4 | 7, 4 |
| Periods of service, last page | 275, 4 | 401, 9 | 560, 15 | 2,331, 189 |
| Assignments, first page | 130, 16 | 27, 19 | 22, 17 | 25, 18 |
| Assignments, last page | 880, 17 | 886, 25 | 889, 35 | 922, 423 |
| Unit roles, first page | 17, 3 | 5, 3 | 4, 4 | no unit roles |
| Unit roles, a page near the end | 82, 4 | 141, 7 | 235, 22 | no unit roles |
| Qualifications, first page | 34, 4 | 5, 3 | 4, 4 | 4, 3 |
| Qualifications, last page | 280, 3 | 404, 6 | 564, 15 | 2,381, 189 |

- The lists now compare `REALM_ID || ''`, so they take the indexes of the export, such as `IDX_FUHITO_PERSON_EXPORT`. The assignments got `IDX_FUHITO_ASSIGNMENT_LIST`.
- A row of a period of service, a unit role, or a qualification comes with the user of its person. Before, the database looked up the person of every skipped row too. Now it cuts the page from the IDs, and looks up the persons of the page alone.
- The number of rows of a page is a parameter, which PostgreSQL does not know when it makes one plan for all values. It then expected a tenth of the realm and read whole tables for the join, which took 50 ms in a realm of any size. So the query also has the fixed limit of 1,000, the largest page.
- The search of periods of service by the end of the contract is as before. With the page cut from the IDs, its first page in the realm of 1,000 people took 1,542 ms in place of 6.

The parameter `first` has no limit. The largest `first` costs about as much as the last page, and some lists have no cursor.

## The names of users that LDAP provides

A person with no names in its record shows the name of its Keycloak user, and an export has the usernames. Keycloak has no read of many users by ID, and its read of one imported LDAP user asks LDAP when the user is not in the cache.
So the extension reads the rows of the users in the tables of Keycloak, with one query for a page. A user that LDAP provides has a row when "Import Users" is on.
The realm had 10,000 imported users, and each answer of the LDAP server took 1 ms longer. Each time is the median of three in milliseconds.

| Read | One user at a time | The rows | LDAP queries before | LDAP queries now |
|---|---|---|---|---|
| 100 people, users not in the cache | 356 | 8 | 100 | 0 |
| 100 people, users in the cache | 8 | 9 | 0 | 0 |
| 1,000 people, users not in the cache | 5,100 | 19 | 1,000 | 0 |
| 1,000 people, users in the cache | 23 | 18 | 0 | 0 |

A user with no row is still read one at a time, and each read asks its provider. This is so for "Import Users" off, and for a provider that keeps its users elsewhere.

## The search of people by a text

`GET /people?q=` finds a text anywhere in a name, so it reads the names of every person of the realm. Before, it read the names of every realm, and a search with few matches also read the people of every realm.
Measured on 2026-12-08 on top of commit `03b16103`, with the eleven realms of "After the indexes on the realm and the dates" above and one more of 500,000 people. The people of the realm of 50,000 have Keycloak users, whose names the search reads too. Each number is the median of eight requests after eight others. Each cell has the ms before and after.

| Read | 1,000 people | 20,000 people | 50,000 people | 500,000 people |
|---|---|---|---|---|
| A text that no name has | 5, 4 | 165, 7 | 181, 29 | 169, 136 |
| A text that one name has | 5, 4 | 176, 9 | 188, 31 | 186, 150 |
| A text that every name has, first 100 | 7, 4 | 256, 10 | 253, 17 | 219, 161 |
| The count of a text that no name has | 244, 3 | 245, 7 | 267, 28 | 268, 123 |
| The count of a text that every name has | 319, 3 | 321, 10 | 329, 23 | 408, 258 |

- The names are found by `IDX_FUHITO_PERSON_NAME_REALM`, and the people by `IDX_FUHITO_PERSON_EXPORT`. Both are on `REALM_ID || ''`.
- The search finds the matching names with `in`, not with `exists`. With `exists`, PostgreSQL expected a cost for the count that is far too high, and compiled the statement with JIT. That took 100 ms of the 106 ms of the count in the realm of 1,000 people.
- A longer text is not faster. A text of one letter that no name has takes as long as one of three letters.

The search of org units, `GET /org-units?q=`, does not name the realm of the names. It reads them by the versions of the realm, or reads the whole table when PostgreSQL takes that for cheaper. With the realm of the names, the search in a new realm of 5,001 org units took 60 seconds in place of 31 ms while the statistics were old. PostgreSQL took the realm for empty and compared every version with every name.

## The filter by work location and cost center

`GET /org-units/{id}/members` takes `workLocation` and `costCenter`. The value that applies to a member is the one of the assignment, else of its org unit, else of the nearest unit above in the default hierarchy.
Three ways to find it in the database were measured on the realm of the first table, with the work locations and cost centers that `scripts/bench/seed.sql` gives it. The company has a work location that applies almost everywhere.
Run on 2026-11-17 on top of commit `ec5cc41`, on the same machine. Each number is the best of seven requests, in ms.

| Read | No filter | Down from the units with the value | Up from each unit of the read | Down the subtree with the values |
|---|---|---|---|---|
| Members of a team, by the work location of the company | 12 | 105 | 16 | 15 |
| Members below a division, 1,000 people, by the work location of the company | 68 | 163 | 74 | 60 |
| Members below the company, first page, by the work location of the company | 123 | 215 | 409 | 116 |
| Members below the company, first page, by the work location of one division | 123 | 107 | 412 | 107 |

- The first way starts at the units that have the value, and walks down into the children with no value of their own. It walks every unit where the value applies, also for a read of one team.
- The second walks up from each unit of the read until a unit has a value. For the whole company that is about three steps for each of its 5,000 units.
- The third gives each unit the values of its parent while it walks down the subtree. That is right only in the default hierarchy, because the values come down that one.

The extension uses the third for a read below a unit in the default hierarchy. A read of one unit walks up from that unit.
A read below a unit in another hierarchy uses the second, because the parents there are not the ones that give the values. A project with 100 teams below it took 63 ms with the filter and 66 ms without. A copy of the whole tree as another hierarchy took 434 ms for the first page, against 123 ms without the filter.
No way looks up an org unit by its work location or its cost center, so these columns have no index.

## The filters of the list across the realm

`GET /assignments` takes the seven filters of `GET /org-units/{id}/members`. Three of them need the tree. `workLocation` and `costCenter` need the value that applies to the org unit of each assignment, and `seconded` needs its legal entity.
Two ways to find them for the org units of a whole realm were measured on the realm of the first table. Both return the same rows.
Run on 2026-12-25 on top of commit `1a9ceb81`, on the same machine. Each number is the best of six runs of the statement alone in the database, in ms. The two ways took turns.

| Read | Up from every unit of the realm | Down from the units with the value, or from the legal entities |
|---|---|---|
| First page, by the work location of the company | 112 | 16 |
| Count, by the work location of the company | 123 | 27 |
| First page, by the work location of one division | 115 | 4 |
| Count, by the work location of one division | 120 | 10 |
| 1,000 assignments, by the cost center of one division | 142 | 27 |
| First page, by the work location of the company and that cost center | 121 | 22 |
| First page, people who are seconded | 544 | 174 |
| Count, people who are seconded | 494 | 57 |
| First page, people who are not seconded | 526 | 24 |
| Count, people who are not seconded | 500 | 57 |

- The first way walks up from each of the 5,000 units of the realm until a unit has a value, or is a legal entity. PostgreSQL also compiled its statement for a secondment with JIT, because it expected a high cost. That was about 500 ms of the read.
- The second starts at the units that have the wanted value, and walks down into the units below with no value of their own. For a secondment it starts at the legal entities, and walks down until the next legal entity. It visits each unit once.

The extension uses the second for a read across the realm. With `orgUnitId` the read walks up from that one unit, as the list of its members does.

The rows of a walk have no index, and PostgreSQL expects about ten of them. One version of the read of seconded people joined them to the assignments. PostgreSQL then read all 5,001 rows of the walk again for each of the 50,000 assignments, and the page took 17 seconds. So the read asks two sub-selects whether the org unit has a legal entity, and whether that one is the employer. PostgreSQL reads each sub-select once into a hash. `RealmWalkPlanIT` checks that.

Nobody is seconded in this realm, so the page of seconded people is at its slowest. It looks at every assignment of the date in the order of the ID, and looks up the period of service of each for its employer. The count joins them all at once.

The requests through Keycloak, as `scripts/bench/run.sh` measures them. Each number is the best of five, in ms. The second column is the same filter on the members below the company, which has every assignment too.

| Read | `GET /assignments` | Members below the company |
|---|---|---|
| First page, no filter | 31 | 157 |
| First page, by the work location of the company | 48 | 145 |
| First page, people who are not seconded | 56 | 270 |
| First page, people who are seconded | 189 | 213 |

The other reads across the realm.

| Read | ms |
|---|---|
| First page, by the work location of one division | 31 |
| Count, by the work location of one division | 20 |
| 1,000 assignments, no filter | 191 |
| 1,000 assignments, by the cost center of one division | 137 |
| First page, active people | 30 |
| First page, people on leave, of whom there are none | 9 |
| Count, people who are seconded | 67 |

## The sync from user attributes

`BATCH=1 scripts/bench/run.sh` also runs `POST /attribute-sync/run` twice. Each of the 50,000 users has a department. The first run adds 50,000 assignments.

Each version keeps the changes of the versions on its left.

| Run | One transaction | Pieces of 100 users | Attributes of all users read at once |
|---|---|---|---|
| First run | fails | fails | 84 s |
| Nothing changed | fails | fails | 16 s |

What the runs showed.

- The time went into the read of the users, before any write. The API of Keycloak loads one user at a time, and each load first looked through every user that the transaction had loaded. The run passed the 300 seconds of a transaction in that read alone.
- One query on the tables of Keycloak now reads the attributes that the sync needs.
- The pieces keep each transaction short. A first run writes an assignment, and often a person and a period of service, for each user through the services.
- With nothing to change, a run still asked for the periods of service and the reporting line of each user. That was the 16 seconds. The next section is about that.

### The reads of a piece at once

A run works in pieces of 100 users. These are the reads of one piece when nothing changes.

| Read | Before | After |
|---|---|---|
| The periods of service of the users | 100 queries, and one more for the person of each period of service | 1 query |
| The reporting lines of their assignments | 100 queries, and one more for the manager of each line | 1 query |
| Whether their managers exist | 1 call of the API of Keycloak for each user with a manager | 1 query on the tables of Keycloak |

A manager who is not in the tables of Keycloak is still looked up through the API, because a user storage provider can hold that user.

Measured on 2026-11-16, before and after the change at the same commit. One run each.

| People | Run | Before | After | Time saved |
|---|---|---|---|---|
| 50,000 | First run | 96 s | 79 s | 18% |
| 50,000 | Nothing changed | 19.5 s | 3.7 s | 81% |
| 500,000 | First run | 919 s | 699 s | 24% |
| 500,000 | Nothing changed | 183 s | 33 s | 82% |

The users of the seed have no manager, so these runs did not measure the third read.

## The batch jobs in a realm ten times as large

`PEOPLE=500000 UNITS=50000 BATCH=1 scripts/bench/run.sh`. One run each.

| Job | First run | Nothing changed |
|---|---|---|
| Sync from user attributes | 933 s | 186 s |

What the runs showed.

- The times grow about in line with the number of people. A first run is one write at a time through the API of Keycloak or through the services, about 1,000 to 2,000 a second.
- A call that took more than 300 seconds did all its work and then answered with the status 500. The transaction of the request had ended by then, and its end failed. Now a long job ends that transaction before it starts.
- A sync with nothing to change was close to that limit of 300 seconds for 500,000 people, because it asked for the periods of service and the reporting line of each user. It now takes 33 seconds. See "The reads of a piece at once" above.

## The fill and the clear of an attribute

After the reads, `scripts/bench/run.sh` defines a required attribute of people with `fillValue`, and deletes it with `clearValues=true`. Then it does the same for org units. It runs this three times. `FILL=0` leaves it out.
The fill of people writes the value into 50,000 rows, and the fill of org units into the 6,001 versions of 5,001 org units. Each clear removes it from as many rows.

Run on 2026-11-21 at commit `7b724d8`, with Keycloak 26.8.2 and PostgreSQL 18, on a laptop with an Apple M4 Pro and 48 GB of memory. Docker (OrbStack 29.8.2) had 2 CPUs and 8 GB of memory for Keycloak and PostgreSQL together.
Each number is the time of one request, measured by curl on the same machine.

| Write | Rows | Round 1 | Round 2 | Round 3 |
|---|---|---|---|---|
| Fill of people | 50,000 | 1,842 ms | 1,755 ms | 1,783 ms |
| Clear of people | 50,000 | 1,869 ms | 1,605 ms | 1,541 ms |
| Fill of org units | 6,001 | 614 ms | 580 ms | 573 ms |
| Clear of org units | 6,001 | 542 ms | 577 ms | 561 ms |

What the runs showed.

- The write holds the realm alone for the whole request. So the other writes of the realm wait up to about 2 seconds for a fill or a clear of 50,000 people, and about 0.6 seconds for one of 5,000 org units. That is short enough to keep the lock.
- For people, the statements took about 0.7 seconds in the database. The update of the attributes took about 300 ms, the count up of the versions about 250 ms, and the read of the IDs and the check of the size about 60 ms each. The rest of the time went into the 50,000 entries of the change log and the admin events, which Keycloak writes one by one.
- For org units, the update of the 6,001 versions took about 420 ms of the 0.6 seconds. The scan and the new JSON text took 11 ms of it. The database checks the exclusion constraint of the versions for each new row.
- The other values of a row keep their text, as the update reads the text of each value with `json_each` and writes it back as it was.

## The assignments that end on the start of another

A read of an assignment lists in `endedOnStart` the assignments of the same person that end on its start with the same primary flag. A list reads them for all its entries with one query. In the realm of the first table, three people in ten moved in 2024, so the assignment of each of them from 2024 lists the one before it.

`main` at commit `ebf98f1` and the change at commit `ad1f8b6` ran at the same time, each with its own Keycloak and PostgreSQL in Docker, filled by `scripts/bench/seed.sql`. Each request went to one and then to the other, so both saw the same load of the machine. Each number is the best of 30 requests, in ms.
Run on 2026-11-22 on the same laptop. Other jobs used the machine during the run, so both columns are a little higher than the first table.

| Read | Path | Before | After |
|---|---|---|---|
| One org unit | `/org-units/u-4321` | 3 | 4 |
| People, first page | `/people?max=100` | 3 | 3 |
| Assignments, first page | `/assignments?max=100` | 20 | 20 |
| Assignments, page of 1,000 | `/assignments?max=1000` | 150 | 157 |
| Members of a team | `/org-units/u-4321/members` | 4 | 5 |
| Members below the company, first page | `/org-units/u-0/members?includeDescendants=true&max=100` | 82 | 86 |
| Members below a division, 1,000 people | `/org-units/u-1/members?includeDescendants=true&max=1000` | 40 | 51 |
| Assignments of a person | `/people/p-12345/assignments?includePath=true` | 5 | 5 |
| History of a person | `/people/p-12345/history` | 4 | 5 |
| One assignment after a move | `/assignments/a-12342` | 2 | 3 |
| History of a person who moved | `/people/p-12342/history` | 5 | 5 |

What the runs showed.

- A list of 1,000 assignments costs 7 to 11 ms more. The query took about 10 ms of that in `EXPLAIN ANALYZE`. A page of 100 costs at most 4 ms more. A read of one assignment or of one person costs about 1 ms more.
- The query takes the last row of an assignment as the one with the latest start, which the unique key gives in one step. With `not exists` on a later row, PostgreSQL took the GiST index of the periods of the rows, and the query of 1,000 assignments took 14 ms.
- Later, that GiST index got the condition `daterange(VALID_FROM, VALID_TO) IS NOT NULL`, as the ones of the versions and the links of org units have. Before, PostgreSQL took it for every lookup of the rows of an assignment by its ID, with old and with fresh statistics. With 5,000 assignments in a new realm, this query for 10 assignments took 0.208 ms with the GiST index and 0.048 ms with `UK_FUHITO_ASSIGNMENT_FROM`. Now the unique key serves every such lookup. The GiST index of the periods of unit roles got the same condition after that, and with 5,000 unit roles in a new realm each read of them by the period of service or by the org unit now takes `IDX_FUHITO_UNIT_ROLE_PERIOD_OF_SERVICE` or `IDX_FUHITO_UNIT_ROLE_ORG_UNIT` in 30% to 75% of its time before.
- Later, the unit roles got `IDX_FUHITO_UNIT_ROLE_ROLE` on the role and the ID. A page of the unit roles of one role reads them in the order of the ID. While the statistics did not know a new realm, PostgreSQL read every unit role of the role, looked up the period of service and the person of each one, and sorted them all for the page. The first page of 100 took 8.4 ms for a role with 1,667 unit roles and 95 ms for one with 15,000. With the index it takes 0.44 ms and 0.59 ms, with old and with fresh statistics. A read that also names the org unit compares `ROLE_ID || ''`, so it still finds its rows by the unit. That holds for the search with a role and an org unit and for the walk up for the holders of one role. With a plain comparison, the walk took the new index while the statistics were old. For the role with 1,667 unit roles, the first page of its holders then took 0.96 ms in place of 0.033 ms.
- `IDX_FUHITO_ASSIGNMENT_PERIOD_OF_SERVICE` got `VALID_TO` after the period of service. In this realm a period of service has 1.3 rows of assignments, so the plan reads all rows of the period of service and checks the end after. With the statistics of 13 rows for each period of service, the plan puts the end into the condition of the index.

## A new work location of an org unit

After the reads, `scripts/bench/run.sh` gives three org units another work location, with a body made from the read of the unit on the date of the change. `PLACES=0` leaves it out.
Each write counts up the version of each unit below and each assignment whose read changes, and records a propagated change of each. Such a write holds the realm alone. See "Propagated changes" in [keycloak-integration.md](keycloak-integration.md).
200 ms after each write starts, the script sends `POST /org-units` for a new unit. That write shares the realm, so it waits for a write that holds the realm alone.

`main` at commit `036b1ff2` and the change at commit `2237705a` ran one after the other, each with its own fill of the realm, on the same laptop as above. One request each, in ms.

| Write | Propagated changes | Before | After | New unit, before | New unit, after |
|---|---|---|---|---|---|
| A team with 10 members, from today | 9 | 58 | 99 | 14 | 53 |
| The company, from its first date | 47,373 | 38 | 6,478 | 10 | 6,280 |
| The company, from today | 36,439 | 35 | 4,235 | 10 | 4,052 |

What the runs showed.

- The realm is held alone for the whole write. So the other writes of the realm wait up to about 6.5 seconds for a new work location of the whole company, and about 0.1 seconds for one of a team. The team was done before the new unit came. An earlier run of the change gave 87, 5,459, and 3,620 ms.
- The change from the first date covers every period of every assignment with no work location of its own, also the periods that ended in 2024. The change from today covers the periods of today.
- The update of the versions of the assignments took 5.2 of the 6.5 seconds, and 3.4 of the 4.2 seconds. The version was on every row of an assignment, so each row got a new row version. PostgreSQL then checked the two exclusion constraints of the assignments for each one. In a transaction that dropped the two constraints, the same update of 45,000 assignments took 0.5 seconds instead of 3.5. So the version of an assignment moved to a table of its own, as the next part shows.
- The walk down from the company over every date took about 8 ms for 5,001 units. The read of the 76,543 rows of assignments that take a value took about 7 ms, and the count up of 7,287 org units about 12 ms. Most of the rest is the 47,373 entries of the change log.
- A fillfactor of 80 on the table of assignments did not help. Most rows of a page got a new version at once, so few of them fit on the same page.

### The version of an assignment in a table of its own

The version of an assignment is in `FUHITO_ASSIGNMENT_VERSION`, with one row for each assignment. That table has no exclusion constraint, and the rows of the periods have no version. So the count-up of many assignments is one update of small rows. A read of assignments reads their rows as before, and then the versions of those assignments with one more query.

`main` at commit `7af0d069` and the change at commit `82de94f0` ran one after the other, each with its own fill of the realm, three times each. Run on 2026-11-24 with Keycloak 26.8.2 and PostgreSQL 18, on the same laptop as above. Docker (OrbStack 29.8.2) had 2 CPUs and 8 GB of memory for Keycloak and PostgreSQL together. Other jobs used the machine during the run.
Each number is the median of the three runs in ms, with the lowest and the highest in parentheses. A write was one request in each run, and a read the best of five.

| Write | Propagated changes | `main` | Change | New unit, `main` | New unit, change |
|---|---|---|---|---|---|
| A team with 10 members, from today | 9 | 43 (36–50) | 44 (42–53) | 9 (8–13) | 8 (7–10) |
| The company, from its first date | 47,844 | 7,502 (7,457–7,780) | 1,204 (1,189–1,425) | 7,317 (7,269–7,586) | 1,018 (997–1,248) |
| The company, from today | 36,612 | 5,306 (5,234–5,549) | 1,033 (939–1,047) | 5,134 (5,065–5,375) | 843 (773–862) |

The time of the write of the company from its first date in the database, by `pg_stat_statements`, which was reset before the write.

| Part | `main` | Change |
|---|---|---|
| The update of the versions of the assignments | 6,425 (6,323–6,648) | 169 (167–180) |
| The entries of the change log | 428 (423–441) | 412 (397–440) |
| The other statements | 49 (48–49) | 48 (48–49) |
| The whole write, by curl | 7,502 (7,457–7,780) | 1,204 (1,189–1,425) |

The reads that read many assignments.

| Read | Path | `main` | Change |
|---|---|---|---|
| Members of a team | `/org-units/u-4321/members` | 13 (12–16) | 17 (13–20) |
| Members below a division, 1,000 people | `/org-units/u-1/members?includeDescendants=true&max=1000` | 62 (61–63) | 68 (68–73) |
| Members below a division, by cost center | `/org-units/u-1/members?includeDescendants=true&max=1000&costCenter=cc-1` | 62 (61–66) | 66 (62–66) |
| Members below the company, page 400 | `/org-units/u-0/members?includeDescendants=true&first=40000&max=100` | 281 (280–283) | 279 (276–281) |
| Assignments, first page | `/assignments?max=100` | 27 (25–28) | 29 (26–29) |
| Assignments, page of 1,000 | `/assignments?max=1000` | 184 (174–190) | 183 (175–188) |

With 500,000 people and 50,000 org units, as in "A realm ten times as large", each side ran once.

| Write | Propagated changes | `main` | Change | New unit, `main` | New unit, change |
|---|---|---|---|---|---|
| A team, from today | 9 | 83 | 85 | 17 | 13 |
| The company, from its first date | 468,588 | 75,390 | 14,054 | 75,216 | 13,890 |
| The company, from today | 360,439 | 50,045 | 11,139 | 49,884 | 10,962 |

In the write from the first date, the update of the versions of 432,544 assignments took 64,082 ms on `main` and 1,896 ms with the change. The 468,590 entries of the change log took 5,249 and 5,487 ms.

What the runs showed.

- The other writes of the realm wait about 1 second for a new work location of the whole company, in place of 7.3 seconds. A team still takes about 45 ms.
- The update of the versions writes one row for each of the 44,200 assignments, with no exclusion constraint to check. It took 0.17 seconds in place of 6.4.
- The 47,844 entries of the change log took 0.4 seconds. Most of the rest of the write is outside the database.
- A read of assignments sends one more query for their versions. It took 0.5 ms for a page of 1,000 assignments, and 1.6 ms for the 1,000 members below a division, by `EXPLAIN ANALYZE`. The reads above took at most 6 ms more than on `main`.
- Later, that query looks up the version of each ID in a sub-select, which takes `PK_FUHITO_ASSIGNMENT_VERSION`. With all IDs in one condition, PostgreSQL scanned the whole table while the statistics knew only a few of its rows, as during an import into a new realm. With 5,000 assignments in the new realm, the versions of 10 of them took 0.201 ms with the scan and 0.026 ms by the key. A lookup by the key takes 2 to 3.5 µs for each ID in a table of any size. For 1,000 IDs, a scan of a small table is faster. With 5,000 rows, it took 0.25 ms in place of 2.3 ms.
- A read of one person or one assignment did not change.
- With 500,000 people, the read of 1,000 members below a division took 173 ms in place of 112, in one run of each. Its statements took 61 ms in the database in place of 57. A page of 1,000 assignments took 208 ms in place of 195.

## A change of the order of the names

At the end, `scripts/bench/run.sh` gives each of the 50,000 people a Keycloak user with a first name and a last name, and takes the names out of the person records. So the read of each person gives the name of its user. `scripts/bench/seed-names.sql` does that with SQL. `ORDER=0` leaves it out.
Then it changes the realm attribute `fuhito.nameOrder` with `PUT /admin/realms/{realm}`, three times to `family-first` and back to `given-first`. Each change gives all 50,000 people a new version and a propagated change.

Run on 2026-11-22 on top of commit `036b1ff`, with Keycloak 26.8.2 and PostgreSQL 18, on a laptop with an Apple M4 Pro and 48 GB of memory. Docker (OrbStack 29.8.2) had 2 CPUs and 8 GB of memory for Keycloak and PostgreSQL together. Other jobs used the machine during the run.
Each number is the time of one request, measured by curl on the same machine.

| Update of the realm | Propagated changes | Round 1 | Round 2 | Round 3 |
|---|---|---|---|---|
| To `family-first` | 50,000 | 1,110 ms | 1,262 ms | 1,381 ms |
| `family-first` again | 0 | 16 ms | 9 ms | 9 ms |
| To `given-first` | 50,000 | 1,173 ms | 1,270 ms | 1,285 ms |

An earlier run of the same code gave 872 to 1,088 ms for a change, and 4 to 5 ms for the same value again.

What the runs showed.

- The change takes the lock of the realm alone from the event of Keycloak to the end of the request. So the other writes of the realm wait about 1 to 1.4 seconds for a change that reaches 50,000 people.
- The insert of the 50,000 entries took 490 to 680 ms in the database. Its select of the people took about 150 ms of that. The count-up of the versions took 460 to 700 ms. Both are one statement for the whole realm.
- The same value again took at most 16 ms. Keycloak sends no event for it, so the extension does nothing.
- The entries go in with one statement, and the change adds no admin event. The fill of an attribute above writes an entry and an admin event for each row, one by one.

## An import at the body limit of Keycloak

Run on 2026-12-01 at commit `09b8b2c8`, with Keycloak 26.8.2 and PostgreSQL 18, on the same laptop. One run each, measured by curl. Each realm was empty before its first import.

Each file has one person, one period of service, and one assignment for each of N people, in 100 org units. Keycloak takes a body of 10 MiB by default, which is such a file for about 41,000 people.

| N | Size | New rows | The same file again | Change of the names of the people | Change of the assignments |
|---|---|---|---|---|---|
| 5,000 | 1.2 MiB | 4 s | | 4 s | 14 s |
| 10,000 | 2.3 MiB | 6 s | | 7 s | 31 s |
| 20,000 | 4.7 MiB | 13 s | | 18 s | 67 s |
| 41,000 | 9.8 MiB | 24 s | 29 s | | |

What the runs showed.

- The time grows about in line with the number of rows.
- A new row takes about 0.2 ms. A changed assignment took about 3 ms. Each one ran 20 statements of its own.
- One file of 9.7 MiB that changed the names and the assignments of 37,000 people did not end in 300 seconds. The transaction of Keycloak timed out then. The import failed with the status 500 and wrote nothing.
- An import holds the realm alone for all of its time. So the other writes of the realm wait that long, at most the 300 seconds above.
- A removal of a user in Keycloak that came 3 seconds after the start of the import of 41,000 new people waited 21 seconds and then went through. That was before such a change got a wait of 5 seconds. See "A change in Keycloak that waits for a bulk write" in [keycloak-integration.md](keycloak-integration.md).

### Changed assignments, stored together

Later, an import stores the new details of assignments together, as it does with new assignments. A row that also changes the end of its assignment is still stored alone.

Run on 2026-12-23 before and after that change, with Keycloak 26.8.2 and PostgreSQL 18, on the same laptop. One run each. The laptop was slower than in the runs above, so compare only the numbers here. The files are the ones above, with one that sets `allocationPercent` of each assignment.

| N | Before | After | Statements for each row, before | After |
|---|---|---|---|---|
| 5,000 | 21.0 s | 3.2 s | 20 | 4 |
| 10,000 | 46.0 s | 6.6 s | 20 | 4 |
| 20,000 | | 14.0 s | | 4 |

New rows and changed names took the same time before and after.

## The reads of a client with a range

A client whose realm attribute names org units reads through conditions that Hibernate adds to every query. A client with `*` gets none, so its queries stay as they are.
The realm had 50,000 people and 5,000 org units. Each time is the best of three in milliseconds, on the same server.

| Read | `*` | One team, 10 people | All org units by ID |
|---|---|---|---|
| Every org unit, first page of 100 | 41 | 14 | 53 |
| Members below the company, first page of 100 | 121 | 19 | 200 |
| Members below the company, count | 69 | 9 | 109 |
| People, first page of 100 | 8 | 51 | 49 |
| People, count | 8 | 156 | 160 |
| Assignments, page of 1,000 | 150 | 34 | 242 |
| Periods of service, count | 10 | 252 | 265 |
| One person | 4 | 8 | 16 |
| History of a person | 12 | 31 | 77 |

- The count of people looks at every person of the realm, so it costs the same for a small range as for a large one.
- With the org units as an array, PostgreSQL searched it from its start for each row. The page of 1,000 assignments then took 12 seconds for the client with all org units. So they are the keys of a JSON object.

## What the numbers say

- A read about one org unit, one person, or one page of people does not grow with the realm.
- A read of the whole tree costs about 80 ms for 5,000 org units, also for the first page. The database walks the whole tree and orders it before it cuts the page. A subtree costs as much as its own size.
- The members below the whole company cost more on a late page. The database counts past the skipped rows. A reader that goes through all people pays that on every page.
- The effective changes scanned the tables of periods of service, terms, and assignments in the first run, because no index started with the realm and a date. The indexes above fixed that.
- The tree does not need another table design for 5,000 org units. A walk over them stays below 100 ms. For 50,000 org units see the section above.

## Not measured

- The token mapper.
- Writes other than the fill and the clear of an attribute, the change of the order of names, and the new work locations above.
- An import that changes the work location of many stored units. Each such row reads what applies below its unit before and after the write.
- More than one request at the same time.
