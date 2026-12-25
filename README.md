# keycloak-fuhito

[![codecov](https://codecov.io/gh/exoego/keycloak-fuhito/graph/badge.svg?token=7xvNfUdlJX)](https://codecov.io/gh/exoego/keycloak-fuhito)

A Keycloak extension that stores organization structure and its history for each realm.

![Systems write org changes to fuhito inside a Keycloak realm. Other systems read the org structure on any date, and tokens carry the assignments of today.](docs/images/concept.svg)

It answers questions like these.

- Which org units exist, and how do they form a tree?
- Who works in which org unit, with which job title and occupation?
- What was the answer on a given date in the past, or what will it be on a future date?
- Who approved a change, and when did it take effect?

The name comes from [Fujiwara no Fuhito](https://en.wikipedia.org/wiki/Fujiwara_no_Fuhito), a statesman of Japan who lived from 659 to 720.
He took part in writing the Taihō Code and the Yōrō Code.
These codes set the offices of the government, their hierarchy, and the ranks of the people who held them.

## Status

This project has no release yet, and its API can still change.

What works today:

- Org units with a tree, dated changes, moves, and ends.
- Several hierarchies of the same org units, such as the line organization and a regional one.
- Lateral units outside the line organization, such as committees and project teams.
- Rollup units that gather org units of other trees in a hierarchy of their own.
- Mergers and splits of org units, with the units that follow them.
- Reorganizations of many org units in one transaction.
- People with or without a Keycloak user, with a name and a phonetic name that can change on a date.
- Employments, each a person at an employer with a staff number, and their periods of service with terms that change over time, such as employment type, grade, leave, and work percentage.
- External employers, such as a staffing agency, for people that no legal entity of the realm employs.
- Assignments of a person to any number of org units at once, with job title, occupation, and a primary flag.
- A work location and a cost center on each org unit, which its members take unless their assignment has its own.
- Reporting lines, and managers derived from the heads of org units.
- Roles over org units that are not membership, such as an approver.
- Qualifications of people, such as licenses and certificates.
- One call for a promotion, a move to another org unit, a transfer to another employer, a leave, and a return.
- Reads of the state on any date, and of the full history.
- A list of the changes that take effect in a range of dates.
- Change orders with an approver, and a change log of every write.
- Reference data that the realm defines, such as unit types and job titles, and kinds of its own.
- Free attributes with a name and a type that the realm defines.
- The IDs that other systems have for each record, and a read that finds a record by one.
- Bulk import by JSON and CSV with a dry run.
- An export of every stored row of a realm, and a restore of it.
- A mask and an erase of the personal data of a person who left.
- Protocol mappers that add current assignments and roles over org units to tokens.
- An optional link from an org unit to a Keycloak organization.
- A sync from user attributes that an identity provider fills over SCIM.
- Messages in English and Japanese.

The [issues with the label `decision`](https://github.com/exoego/keycloak-fuhito/issues?q=label%3Adecision) say why the design is as it is.

## Scope

A realm holds one legal entity or several, for example a group of companies.
A legal entity is an org unit whose unit type is marked as one. Every period of service names the legal entity that employs the person, or an employer outside the realm, such as a staffing agency.
A realm can hold several top-level org units, for example several hospitals of one corporation.
Each of them has its own tree of org units.

The extension checks these things about a caller.

- The role of the caller. There are five roles.
- The systems that the client of the caller may write for.
- The org units that the client of the caller may read and write.
- How far ahead a caller with only the role for the structure may read.
- The permission of Keycloak, for a write that also changes data of Keycloak.

It does not decide which end user of an application may see which person. The application decides that.
See [Admin REST API](docs/keycloak-integration.md#admin-rest-api).

[docs/concepts.md](docs/concepts.md) defines the terms.
[docs/history.md](docs/history.md) explains how dated changes and the change log behave.
[docs/import.md](docs/import.md) explains bulk import by JSON and CSV.
[docs/scim.md](docs/scim.md) explains how data from SCIM reaches the org structure.
[docs/personal-data.md](docs/personal-data.md) explains what is stored about a person, and how to keep, mask, or erase it.
[docs/keycloak-integration.md](docs/keycloak-integration.md) explains how the extension plugs into Keycloak.
[docs/schema.md](docs/schema.md) draws the tables and their foreign keys.
[docs/performance.md](docs/performance.md) has the numbers of a run with a large realm, and says how to repeat it.
[docs/openapi.yaml](docs/openapi.yaml) lists every endpoint with its request and its response, as OpenAPI 3.2.

## Compatibility

| Item | Version |
|---|---|
| Keycloak | 26.8 or later |
| Java | 21 or later |
| Database | PostgreSQL with the extension `btree_gist`, see [Overlap rules in PostgreSQL](docs/keycloak-integration.md#overlap-rules-in-postgresql) |

## Set up a realm

A realm must say where it is before it uses the API. Set the realm attribute `fuhito.timeZone`, for example to `Asia/Tokyo`.
The extension never uses the time zone of the server to decide what today is.
An org unit in another time zone can set its own, for example a branch in another country.

A client that writes for a system, such as an import from the HR system, needs the realm to list that system for it.
Set the realm attribute `fuhito.sources.{clientId}` to the names of the systems, for example `fuhito.sources.hr-sync` to `hr`.
A client with no such realm attribute writes for no system.

A client also needs the realm to say which org units it may read and write.
Set the realm attribute `fuhito.allowedOrgUnits.{clientId}` to `*` for the whole realm, or to IDs of org units with a space between them.
A client with no such realm attribute reads and writes nothing.
See [docs/keycloak-integration.md](docs/keycloak-integration.md).

Before a realm holds data of real people, read [What an operator must know](docs/keycloak-integration.md#what-an-operator-must-know).

## Build

```sh
./gradlew build
```

The build needs JDK 21.

## Test

```sh
./gradlew check
```

The integration tests start Keycloak and PostgreSQL in containers, so they need Docker.
To test another Keycloak version, pass `-PtestKeycloakVersion=26.8.0`.

## Release

Publish a GitHub release with a tag like `v1.0.0`.
The `Publish to Maven Central` workflow takes the version from the tag, runs the tests, and publishes the jar.

The workflow needs a `release` environment in the repository settings with these secrets.

- `SONATYPE_USERNAME` and `SONATYPE_PASSWORD`
- `GPG_PRIVATE_KEY` and `GPG_PASSPHRASE`

The workflow also writes a build provenance attestation for each jar. It says which commit and which workflow run built the jar.
To check a jar from Maven Central against it, run this with the [GitHub CLI](https://cli.github.com/).

```sh
gh attestation verify keycloak-fuhito-1.0.0.jar --repo exoego/keycloak-fuhito
```

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

[Apache License 2.0](LICENSE)
