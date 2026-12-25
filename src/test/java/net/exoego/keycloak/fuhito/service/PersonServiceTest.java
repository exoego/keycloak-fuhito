package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.PersonView.NameSource;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.PeopleNames.japaneseNames;
import static net.exoego.keycloak.fuhito.service.TestIds.employmentId;
import static net.exoego.keycloak.fuhito.service.TestIds.externalId;
import static net.exoego.keycloak.fuhito.service.TestIds.periodOfServiceId;
import static net.exoego.keycloak.fuhito.service.TestIds.personId;
import static net.exoego.keycloak.fuhito.service.TestIds.sourceSystem;
import static net.exoego.keycloak.fuhito.service.TestIds.unitId;
import static net.exoego.keycloak.fuhito.service.TestIds.userId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonServiceTest {

    private final MemoryExternalIdStore externalIds = new MemoryExternalIdStore();
    // The names that Keycloak has. A user with an empty name exists and has no name.
    private static final Map<String, String> KEYCLOAK_NAMES = Map.of("taro", "Taro Yamada", "hanako",
            "Hanako Sato", "nameless", "");

    private static final UserDirectory USERS = new UserDirectory() {
        @Override
        public boolean userExists(UserId userId) {
            return KEYCLOAK_NAMES.containsKey(userId.value());
        }

        @Override
        public Optional<String> displayName(UserId userId) {
            return Optional.ofNullable(KEYCLOAK_NAMES.get(userId.value())).filter(name -> !name.isEmpty());
        }
    };

    private final MemoryPersonStore store = new MemoryPersonStore();
    private final MemoryPeriodOfServiceStore periodsOfService = new MemoryPeriodOfServiceStore();
    private final PersonService service = new PersonService(store, externalIds, USERS,
            id -> !periodsOfService.findByPerson(id).isEmpty());

    private static PersonValues namedPerson(String name) {
        return linkedPerson(null, name);
    }

    private static PersonValues linkedPerson(String userId, String name) {
        return name == null ? new PersonValues(userId(userId), null, null, null, null, null)
                : new PersonValues(userId(userId), TestIds.languageOf("ja"), japaneseNames(name), null, null, null);
    }

    private static PersonValues withIds(String name, String externalId, String source) {
        return new PersonValues(null, TestIds.languageOf("ja"), japaneseNames(name), null, externalId(externalId),
                sourceSystem(source));
    }

    private FuhitoException failureOf(Runnable call) {
        return assertThrows(FuhitoException.class, call::run);
    }

    @Test
    void createsAPersonWithNoUserAndEveryValue() {
        PersonView view = service.createPerson(new PersonValues(null, TestIds.languageOf("ja"),
                Map.of(TestIds.languageOf("ja"), new PersonName("山田 太郎", "やまだ たろう"), TestIds.languageOf("en"),
                        new PersonName("Taro Yamada", null)),
                Map.of("派遣元", "A社"), externalId("P-1"), sourceSystem("hr")));

        Person person = view.person();
        assertEquals(36, person.id().value().length());
        assertNull(person.userId());
        assertEquals(new Localized<>(TestIds.languageOf("ja"), Map.of(TestIds.languageOf("ja"),
                new PersonName("山田 太郎", "やまだ たろう"), TestIds.languageOf("en"), new PersonName("Taro Yamada", null))),
                person.names());
        assertEquals(Map.of("派遣元", "A社"), person.attributes());
        assertEquals(Optional.of(person.id().value()),
                externalIds.idOf(ExternalIdRow.ResourceKind.PERSON, "hr", "P-1"));
        assertEquals(sourceSystem("hr"), person.source());
        assertEquals(new PersonName("山田 太郎", "やまだ たろう"), view.namesFor(null));
        assertEquals(new PersonName("Taro Yamada", null), view.namesFor(TestIds.languageOf("en-US")));
        assertEquals(NameSource.RECORD, view.nameSource());
        assertEquals(view, service.getPerson(person.id()));
    }

    @Test
    void aPersonWithNoNameOfItsOwnShowsTheNameOfKeycloak() {
        PersonView view = service.createPerson(linkedPerson("taro", null));

        assertNull(view.person().names());
        assertEquals(new PersonName("Taro Yamada", null), view.namesFor(TestIds.languageOf("ja")));
        assertEquals(NameSource.KEYCLOAK, view.nameSource());
        assertEquals(Map.of(), view.person().attributes());
        // A request with no languages has no names either.
        assertNull(service.createPerson(new PersonValues(userId("hanako"), null, Map.of(), null, null, null))
                .person().names());
    }

    @Test
    void theNameOfTheRecordWinsOverTheNameOfKeycloak() {
        PersonView view = service.createPerson(linkedPerson("taro", "山田 太郎"));

        assertEquals("山田 太郎", view.namesFor(TestIds.languageOf("en")).name());
        assertEquals(NameSource.RECORD, view.nameSource());
    }

    @Test
    void aLinkedPersonCanHaveNoNameAtAll() {
        PersonView view = service.createPerson(linkedPerson("nameless", null));

        assertNull(view.namesFor(null));
        assertNull(view.nameSource());
    }

    @Test
    void replacesTheNamesAndTheLinkAndAddsTheIdOfAnotherSystem() {
        PersonId id = service.createPerson(new PersonValues(null, TestIds.languageOf("ja"), japaneseNames("山田 太郎"),
                Map.of("a", 1), externalId("P-1"), sourceSystem("hr")))
                .person().id();

        // The person gets an account later.
        PersonView changed = service.replacePerson(id, new PersonValues(userId("taro"), TestIds.languageOf("en"),
                Map.of(TestIds.languageOf("en"), new PersonName("Taro", "やまだ")), null, externalId("E-9"),
                sourceSystem("payroll"))).view();

        assertEquals(userId("taro"), changed.person().userId());
        assertEquals(Localized.ofLanguage(TestIds.languageOf("en"), new PersonName("Taro", "やまだ")),
                changed.person().names());
        assertEquals(NameSource.RECORD, changed.nameSource());
        assertEquals(Map.of(), changed.person().attributes());
        assertEquals(Optional.of(id.value()), externalIds.idOf(ExternalIdRow.ResourceKind.PERSON, "hr", "P-1"));
        assertEquals(Optional.of(id.value()), externalIds.idOf(ExternalIdRow.ResourceKind.PERSON, "payroll", "E-9"));
        assertEquals(sourceSystem("hr"), changed.person().source());

        // With no names of its own, the person shows the name of Keycloak again.
        PersonView nameless = service.replacePerson(id, linkedPerson("taro", null)).view();
        assertNull(nameless.person().names());
        assertEquals(NameSource.KEYCLOAK, nameless.nameSource());

        // Keeping the same link is no conflict. Leaving it out removes it.
        assertEquals(userId("taro"), service.replacePerson(id, linkedPerson("taro", "山田")).view().person().userId());
        assertNull(service.replacePerson(id, namedPerson("山田")).view().person().userId());
    }

    @Test
    void aLinkAnUnlinkAndAnotherUserCountUpTheRecordsOfThePersonAndKeepingTheUserDoesNot() {
        PersonId id = service.createPerson(namedPerson("山田 太郎")).person().id();
        List<PropagatedChange> records = List.of(new PropagatedChange(DerivedValue.PERIOD_OF_SERVICE_USER_ID, "e1"),
                new PropagatedChange(DerivedValue.REPORTING_LINE_MANAGER_USER_ID, "l1"));
        store.readsOfUser.put(id, records);

        assertEquals(records, service.replacePerson(id, linkedPerson("taro", "山田 太郎")).propagated());
        assertEquals(List.of(), service.replacePerson(id, linkedPerson("taro", "山田")).propagated());
        assertEquals(records, service.replacePerson(id, linkedPerson("hanako", "山田")).propagated());
        assertEquals(records, service.replacePerson(id, namedPerson("山田")).propagated());
        assertEquals(List.of(), service.replacePerson(id, namedPerson("山田 花子")).propagated());

        assertEquals(List.of(id, id, id), store.countedUp);
    }

    private static PersonSearch ofUser(String name) {
        return new PersonSearch(userId(name), null, null, null);
    }

    private List<PersonId> idsOnPage(PersonSearch search, Integer first, Integer max, String after) {
        return service.listPeople(search, first, max, after).stream().map(v -> v.person().id()).toList();
    }

    @Test
    void listsEveryoneInPagesOrOnlyThePersonOfAUser() {
        PersonId a = service.createPerson(namedPerson("A")).person().id();
        PersonId b = service.createPerson(linkedPerson("hanako", null)).person().id();
        PersonId c = service.createPerson(namedPerson("C")).person().id();
        List<PersonId> sorted = Stream.of(a, b, c).sorted(Comparator.comparing(PersonId::value)).toList();
        PersonSearch everyone = PersonSearch.EVERYONE;

        assertEquals(sorted, idsOnPage(everyone, null, null, null));
        assertEquals(sorted.subList(1, 2), idsOnPage(everyone, 1, 1, null));
        assertEquals(sorted, idsOnPage(everyone, 0, 100, null));
        assertTrue(idsOnPage(everyone, 0, 0, null).isEmpty());
        assertEquals(List.of(b), idsOnPage(ofUser("hanako"), null, null, null));
        assertTrue(idsOnPage(ofUser("taro"), null, null, null).isEmpty());
        assertEquals(1, service.countPeople(ofUser("hanako")));
        // The user is one more filter, and the paging values work with it.
        PersonSearch hanakoNamedA = new PersonSearch(userId("hanako"), "A", null, null);
        assertTrue(idsOnPage(hanakoNamedA, null, null, null).isEmpty());
        assertEquals(0, service.countPeople(hanakoNamedA));
        assertTrue(idsOnPage(ofUser("hanako"), 1, null, null).isEmpty());
        assertTrue(idsOnPage(ofUser("hanako"), null, 0, null).isEmpty());
        assertEquals("invalid.cursor", failureOf(() -> idsOnPage(ofUser("hanako"), null, null, "!")).errorCode());

        // A cursor goes on after the person that it names.
        assertEquals(sorted.subList(1, 3),
                idsOnPage(everyone, null, null, Cursor.encodeValues(Cursor.PEOPLE, sorted.get(0).value())));
        assertEquals(sorted.subList(2, 3),
                idsOnPage(everyone, null, 1, Cursor.encodeValues(Cursor.PEOPLE, sorted.get(1).value())));
        assertTrue(idsOnPage(everyone, null, null,
                Cursor.encodeValues(Cursor.PEOPLE, sorted.get(2).value())).isEmpty());
        assertEquals("invalid.cursor", failureOf(() -> idsOnPage(everyone, null, null, "!")).errorCode());
        assertEquals("invalid.cursor_with_first",
                failureOf(() -> idsOnPage(everyone, 1, null,
                        Cursor.encodeValues(Cursor.PEOPLE, sorted.get(0).value()))).errorCode());
    }

    @Test
    void deletesAPerson() {
        PersonId id = service.createPerson(namedPerson("A")).person().id();

        service.deletePerson(id);

        assertEquals("person.not_found", failureOf(() -> service.getPerson(id)).errorCode());
        assertEquals("person.not_found", failureOf(() -> service.deletePerson(id)).errorCode());
    }

    @Test
    void findsThePersonOfAUserOrCreatesIt() {
        PersonService.Resolved first = service.forUser(userId("taro"));
        PersonService.Resolved second = service.forUser(userId("taro"));

        assertEquals(userId("taro"), first.person().userId());
        assertEquals(first.person(), first.created().person());
        assertEquals("Taro Yamada", first.created().namesFor(null).name());
        assertEquals(first.person(), second.person());
        assertNull(second.created());
        assertEquals("person.user_unknown", failureOf(() -> service.forUser(userId("nobody"))).errorCode());
        assertEquals("invalid.required", failureOf(() -> service.forUser(null)).errorCode());
    }

    @Test
    void aPersonWithAPeriodOfServiceCannotBeDeleted() {
        PersonId id = service.forUser(userId("taro")).person().id();
        periodsOfService.insertNew(new PeriodOfService(periodOfServiceId("e1"), employmentId("e1"), id, userId("taro"),
                Employer.legalEntity(unitId("employer")), ValidPeriod.startingAt(LocalDate.parse("2020-04-01")), null,
                null, null, null, 1));

        assertEquals("person.in_use", failureOf(() -> service.deletePerson(id)).errorCode());
    }

    @Test
    void rejectsBadValues() {
        service.createPerson(new PersonValues(userId("taro"), null, null, null, externalId("P-1"), sourceSystem("hr")));
        PersonId other = service.createPerson(namedPerson("Other")).person().id();

        assertEquals("invalid.required", failureOf(() -> service.createPerson(null)).errorCode());
        assertEquals("invalid.required", failureOf(() -> service.replacePerson(other, null)).errorCode());
        assertEquals("person.name_required", failureOf(() -> service.createPerson(namedPerson(null))).errorCode());
        assertEquals("person.name_required",
                failureOf(() -> service.replacePerson(other, namedPerson(null))).errorCode());
        assertEquals("invalid.name", failureOf(() -> service.createPerson(namedPerson("  "))).errorCode());
        assertEquals("person.user_unknown",
                failureOf(() -> service.createPerson(linkedPerson("nobody", "X"))).errorCode());
        FuhitoException taken = failureOf(() -> service.createPerson(linkedPerson("taro", "X")));
        assertEquals("person.user_taken", taken.errorCode());
        assertEquals("taro", taken.messageParams().get("userId"));
        assertEquals("person.user_taken",
                failureOf(() -> service.replacePerson(other, linkedPerson("taro", "X"))).errorCode());
        assertEquals("external_id.taken", failureOf(() -> service.createPerson(withIds("X", "P-1", "hr"))).errorCode());
        assertEquals("invalid.required", failureOf(() -> service.createPerson(new PersonValues(null, null,
                japaneseNames("X"), null, null, null))).errorCode());
        assertEquals("invalid.primary_language",
                failureOf(() -> service.createPerson(
                        new PersonValues(userId("hanako"), TestIds.languageOf("en"), Map.of(), null, null,
                        null))).errorCode());
        assertEquals("invalid.name",
                failureOf(() -> service.createPerson(new PersonValues(null, TestIds.languageOf("ja"),
                Map.of(TestIds.languageOf("ja"), new PersonName("X", "x".repeat(256))), null, null,
                null))).errorCode());
        assertEquals("person.not_found",
                failureOf(() -> service.replacePerson(personId("nope"), namedPerson("X"))).errorCode());
    }

    @Test
    void theSameExternalIdIsFineForAnotherSourceAndNeedsASource() {
        service.createPerson(withIds("A", "P-1", "hr"));

        assertEquals(sourceSystem("payroll"), service.createPerson(withIds("B", "P-1", "payroll")).person().source());
        assertEquals("invalid.required", failureOf(() -> service.createPerson(withIds("C", "P-1", null))).errorCode());
        PersonId withSourceOnly = service.createPerson(withIds("D", null, "hr")).person().id();
        assertEquals(List.of(), externalIds.ofResource(withSourceOnly));
    }

    @Test
    void aWriteAsksForTheSystemThatItUses() {
        List<String> asked = new ArrayList<>();
        PersonService checking = service.withGuards(Guards.NONE.withCaller(source -> asked.add(source.value()),
                OrgUnitAccess.ANY));

        PersonId id = checking.createPerson(withIds("山田 太郎", "P-1", "hr")).person().id();
        checking.createPerson(withIds("佐藤 花子", null, "sheet"));
        checking.createPerson(namedPerson("鈴木 一郎"));
        // The stored system and the stored ID use no system.
        checking.replacePerson(id, withIds("山田 次郎", "P-1", "hr"));
        checking.replacePerson(id, withIds("山田 三郎", null, "hr"));
        checking.replacePerson(id, withIds("山田 四郎", "X-9", "payroll"));
        checking.rememberingReads().createPerson(withIds("高橋 五郎", "P-2", "budget"));
        checking.rememberingReads().newPeople((source, value) -> Optional.empty())
                .createPerson(withIds("田中 六郎", "P-3", "ledger"));

        assertEquals(List.of("hr", "sheet", "payroll", "budget", "ledger"), asked);
    }

    @Test
    void aWriteForASystemThatTheCallerMayNotWriteForStoresNothing() {
        PersonService denying = service.withGuards(Guards.NONE.withCaller(source -> {
            throw new IllegalStateException(source.value());
        }, OrgUnitAccess.ANY));
        PersonId id = service.createPerson(withIds("山田 太郎", "P-1", "hr")).person().id();

        assertEquals("hr", assertThrows(IllegalStateException.class,
                () -> denying.createPerson(withIds("佐藤 花子", "P-2", "hr"))).getMessage());
        assertEquals("payroll", assertThrows(IllegalStateException.class,
                () -> denying.replacePerson(id, withIds("山田 次郎", "X-9", "payroll"))).getMessage());

        assertEquals(Optional.empty(),
                externalIds.findByExternalId(ExternalIdRow.ResourceKind.PERSON, sourceSystem("hr"), externalId("P-2")));
        assertEquals(Optional.empty(),
                externalIds.findByExternalId(ExternalIdRow.ResourceKind.PERSON, sourceSystem("payroll"),
                externalId("X-9")));
        assertEquals("山田 太郎", service.getPerson(id).person().names().byLanguage().get(TestIds.languageOf("ja")).name());
    }

    @Test
    void aMaskedPersonTakesNoNameNoAttributeAndNoId() {
        PersonId id = service.createPerson(linkedPerson("taro", null)).person().id();
        PersonService guarding = service.withGuards(new MaskedOnly(id).toGuards());

        assertEquals(id + " names",
                MaskedOnly.refusedField(() -> guarding.replacePerson(id, linkedPerson("taro", "山田 太郎"))));
        assertEquals(id + " attributes", MaskedOnly.refusedField(() -> guarding.replacePerson(id,
                new PersonValues(userId("taro"), null, null, Map.of("desk", "3F"), null, null))));
        assertEquals(id + " externalId", MaskedOnly.refusedField(() -> guarding.replacePerson(id,
                new PersonValues(userId("taro"), null, null, null, externalId("P-1"), sourceSystem("hr")))));
        assertEquals(id + " names", MaskedOnly.refusedField(
                () -> guarding.rememberingReads().replacePerson(id, linkedPerson("taro", "山田 太郎"))));

        // A write that gives none of them passes, and so does a write of another person.
        guarding.replacePerson(id, linkedPerson("taro", null));
        PersonId other = guarding.createPerson(namedPerson("佐藤 花子")).person().id();
        guarding.replacePerson(other, withIds("佐藤 はな", "P-2", "hr"));
        assertEquals(List.of(), externalIds.ofResource(id));
    }

    @Test
    void noPersonIsMadeForOrLinkedToAUserWhosePersonWasErased() {
        PersonId other = service.createPerson(namedPerson("山田 太郎")).person().id();
        PersonId ofHanako = service.createPerson(linkedPerson("hanako", "佐藤 花子")).person().id();
        // Every user that is asked for was erased.
        List<UserId> asked = new ArrayList<>();
        PersonService guarding = service.withGuards(new Guards(SourceAccess.ANY, OrgUnitAccess.ANY, MaskedPeople.NONE,
                RemovedIds.NONE,
                asked::add));

        for (Runnable write : List.<Runnable>of(
                () -> guarding.createPerson(linkedPerson("taro", "X")),
                () -> guarding.forUser(userId("taro")),
                () -> guarding.replacePerson(other, linkedPerson("taro", "山田 太郎")),
                () -> guarding.rememberingReads().newPeople((source, value) -> Optional.empty())
                        .createPerson(linkedPerson("taro", null)))) {
            FuhitoException refused = failureOf(write);
            assertEquals("person.user_erased", refused.errorCode());
            assertEquals(FuhitoException.Reason.CONFLICT, refused.failureReason());
            assertEquals(Map.of("userId", "taro"), refused.messageParams());
        }
        UserId taro = userId("taro");
        assertEquals(List.of(taro, taro, taro, taro), asked);
        assertEquals(Optional.empty(), store.findByUser(userId("taro")));

        // A user that has a person is not asked for. A user that does not exist is unknown first.
        guarding.replacePerson(ofHanako, linkedPerson("hanako", "佐藤 はな"));
        assertEquals(ofHanako, guarding.forUser(userId("hanako")).person().id());
        assertEquals("person.user_taken",
                failureOf(() -> guarding.replacePerson(other, linkedPerson("hanako", "X"))).errorCode());
        assertEquals("person.user_unknown", failureOf(() -> guarding.forUser(userId("nobody"))).errorCode());
        assertEquals(List.of(taro, taro, taro, taro), asked);
    }

    @Test
    void noPersonTakesAnIdThatAMaskOrAnEraseRemoved() {
        PersonId id = service.createPerson(withIds("山田 太郎", "P-2", "hr")).person().id();
        List<String> asked = new ArrayList<>();
        PersonService guarding = service.withGuards(new Guards(SourceAccess.ANY, OrgUnitAccess.ANY, MaskedPeople.NONE,
                (source, externalId) -> asked.add(source.value() + " " + externalId.value())
                        && externalId.value().equals("P-1"),
                ErasedUsers.NONE));

        for (Runnable write : List.<Runnable>of(
                () -> guarding.createPerson(withIds("佐藤 花子", "P-1", "hr")),
                () -> guarding.replacePerson(id, withIds("山田 太郎", "P-1", "payroll")),
                () -> guarding.rememberingReads().newPeople((source, value) -> Optional.empty())
                        .createPerson(withIds("鈴木 一郎", "P-1", "sheet")))) {
            FuhitoException refused = failureOf(write);
            assertEquals("external_id.removed", refused.errorCode());
            assertEquals(FuhitoException.Reason.CONFLICT, refused.failureReason());
            assertEquals("P-1", refused.messageParams().get("externalId"));
        }
        assertEquals(List.of("hr P-1", "payroll P-1", "sheet P-1"), asked);

        // The ID that the person has is not asked for, and another ID passes.
        guarding.replacePerson(id, withIds("山田 次郎", "P-2", "hr"));
        guarding.createPerson(withIds("高橋 五郎", "P-3", "hr"));
        assertEquals(List.of("hr P-1", "payroll P-1", "sheet P-1", "hr P-3"), asked);
        assertEquals(Optional.empty(),
                externalIds.findByExternalId(ExternalIdRow.ResourceKind.PERSON, sourceSystem("hr"), externalId("P-1")));
    }
}
