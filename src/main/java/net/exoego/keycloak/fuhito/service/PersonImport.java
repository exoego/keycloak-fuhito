package net.exoego.keycloak.fuhito.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition.Target;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.LanguageTags;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.service.ImportReport.Outcome;

/**
 * The list of people of one document.
 */
final class PersonImport {

    private static final String PEOPLE = "people";

    private final PeopleImport document;
    private final ListIds ids;
    private final PersonService service;
    private final AttributeRules rules;
    private final PersonService.NewPeople created;
    private final Map<PersonId, Optional<Person>> stored = new HashMap<>();

    PersonImport(PeopleImport document) {
        this.document = document;
        this.ids = new ListIds(document.externalIds);
        this.service = document.people.personService().rememberingReads();
        this.rules = service.attributeRules();
        this.created = service.newPeople((source, value) -> ids.resourceOf(IdKind.PERSON, source,
                value));
    }

    void applyRows(List<ImportPersonRow> rows) {
        document.report.startList(PEOPLE);
        readAhead(rows);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            try {
                ImportPersonRow row = EmptyValues.checkedRow(rows.get(i));
                document.requireFirst(seen, row.source(), ExternalId.ofOptionalField("externalId", row.externalId()),
                        ExtensionId.textOf(row.id()));
                document.report.countRow(PEOPLE, applyRow(row));
            } catch (FuhitoException e) {
                document.report.addError(PEOPLE, i, e);
            }
            document.rowDone.run();
        }
        created.insertNew();
        document.rowDone.run();
    }

    // The stored people that the rows name, and the people of the users that they name by ID.
    private void readAhead(List<ImportPersonRow> rows) {
        List<ImportPersonRow> given = rows.stream().filter(EmptyValues::rowPasses).toList();
        given.forEach(row -> ids.wantId(IdKind.PERSON, document.sourceOf(row.source()),
                ExternalId.ofOptionalField("externalId", row.externalId())));
        ids.readWanted();
        Set<PersonId> personIds = new HashSet<>();
        Set<UserId> userIds = new HashSet<>();
        for (ImportPersonRow row : given) {
            document.namedRecords(ids, row.id(), IdKind.PERSON, row.source(),
                    ExternalId.ofOptionalField("externalId", row.externalId())).forEach(personIds::add);
            if (row.userId() != null) {
                userIds.add(new UserId(row.userId()));
            }
        }
        Map<PersonId, Person> found = service.findAll(personIds);
        personIds.forEach(id -> stored.put(id, Optional.ofNullable(found.get(id))));
        created.readUsers(userIds);
    }

    private Optional<Person> findPerson(PersonId id) {
        return stored.computeIfAbsent(id, service::findPerson);
    }

    private Outcome applyRow(ImportPersonRow row) {
        SourceSystem source = document.sourceOf(row.source());
        UserId userId = row.userId() != null || row.username() != null
                ? document.userId(row.userId(), row.username()) : null;
        Optional<Person> before = row.id() == null
                ? ids.resourceForWrite(IdKind.PERSON, source,
                ExternalId.ofOptionalField("externalId", row.externalId()))
                        .flatMap(this::findPerson)
                : Optional.of(byId(row, source));
        if (before.isEmpty()) {
            // A row never finds a person by its user. The file must name the person of the user.
            Optional<Person> ofUser = userId == null ? Optional.empty() : created.ofUser(userId);
            if (ofUser.isPresent()) {
                throw FuhitoException.dataConflict("import.user_taken",
                        Map.of("userId", userId, "personId", ofUser.get().id()));
            }
            PersonValues values = new PersonValues(userId,
                    LanguageTags.ofOptionalField("primaryLanguage", row.primaryLanguage()),
                    Merged.mergeNames(row, row.names(), null, Merged.PERSON_NAMES),
                    Merged.mergeAttributes(row, row.attributes(), null, rules, Target.PERSON),
                    ExternalId.ofOptionalField("externalId", row.externalId()),
                    source);
            PersonView view = ids.createWithId(IdKind.PERSON, source,
                    ExternalId.ofOptionalField("externalId", row.externalId()), () -> created.createPerson(values),
                    made -> made.person().id());
            document.report.addWrite(new PersonWrite(view));
            return Outcome.CREATED;
        }
        Person person = before.get();
        // A row that leaves out the user keeps the link, and null removes it.
        boolean keepsUser = !row.givesKey("userId", row.userId()) && !row.givesKey("username", row.username());
        UserId linked = keepsUser ? person.userId() : userId;
        Localized<PersonName> names = person.names();
        PersonValues wanted = new PersonValues(linked,
                row.givenOr("primaryLanguage", LanguageTags.ofOptionalField("primaryLanguage", row.primaryLanguage()),
                        names == null ? null : names.primaryLanguage()),
                Merged.mergeNames(row, row.names(), names == null ? Map.of() : names.byLanguage(), Merged.PERSON_NAMES),
                Merged.mergeAttributes(row, row.attributes(), person.attributes(), rules, Target.PERSON),
                ExternalId.ofOptionalField("externalId", row.externalId()), source);
        boolean same = Objects.equals(linked, person.userId())
                && Objects.equals(PersonName.checkedNames(wanted.primaryLanguage(), wanted.names()), person.names())
                && (wanted.attributes() == null ? Map.of() : wanted.attributes()).equals(person.attributes());
        if (same) {
            return Outcome.UNCHANGED;
        }
        created.insertNew();
        PersonService.Replaced changed = service.replacePerson(person.id(), wanted);
        stored.remove(person.id());
        created.forgetUsers(person.userId(), changed.view().person().userId());
        document.report.addWrite(new PersonWrite(false, changed.view(), changed.propagated()));
        return Outcome.CHANGED;
    }

    // A row with an ID changes that person. An external ID beside it must be one of that person.
    private Person byId(ImportPersonRow row, SourceSystem source) {
        PersonId id = row.id();
        Person person = findPerson(id)
                .orElseThrow(() -> FuhitoException.invalidValue("import.id_unknown", Map.of("id", id)));
        ImportMatch.checkSource(id, person.source(), row.source(), row.externalId());
        PeopleImport.requireNames(ids, IdKind.PERSON, id, source,
                ExternalId.ofOptionalField("externalId", row.externalId()));
        return person;
    }
}
