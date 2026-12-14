package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.ExternalId;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.service.PersonView.NameSource;
import net.exoego.keycloak.fuhito.store.UserDirectory;
import org.junit.jupiter.api.Test;

import static net.exoego.keycloak.fuhito.service.PeopleNames.japanese;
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
        public boolean userExists(String userId) {
            return KEYCLOAK_NAMES.containsKey(userId);
        }

        @Override
        public Optional<String> displayName(String userId) {
            return Optional.ofNullable(KEYCLOAK_NAMES.get(userId)).filter(name -> !name.isEmpty());
        }
    };

    private final MemoryPersonStore store = new MemoryPersonStore();
    private final MemoryPeriodOfServiceStore periodsOfService = new MemoryPeriodOfServiceStore();
    private final PersonService service = new PersonService(store, externalIds, USERS,
            id -> !periodsOfService.findByPerson(id).isEmpty());

    private static PersonValues named(String name) {
        return linked(null, name);
    }

    private static PersonValues linked(String userId, String name) {
        return name == null ? new PersonValues(userId, null, null, null, null, null)
                : new PersonValues(userId, "ja", japanese(name), null, null, null);
    }

    private static PersonValues withIds(String name, String externalId, String source) {
        return new PersonValues(null, "ja", japanese(name), null, externalId, source);
    }

    private FuhitoException failure(Runnable call) {
        return assertThrows(FuhitoException.class, call::run);
    }

    @Test
    void createsAPersonWithNoUserAndEveryValue() {
        PersonView view = service.create(new PersonValues(null, "JA", Map.of("JA",
                new PersonName("山田 太郎", "やまだ たろう"), "en", new PersonName("Taro Yamada", null)),
                Map.of("派遣元", "A社"), "P-1", "hr"));

        Person person = view.person();
        assertEquals(36, person.id().length());
        assertNull(person.userId());
        assertEquals(new Localized<>("JA", Map.of("JA", new PersonName("山田 太郎", "やまだ たろう"), "en",
                new PersonName("Taro Yamada", null))), person.names());
        assertEquals(Map.of("派遣元", "A社"), person.attributes());
        assertEquals(Optional.of(person.id()), externalIds.idOf(ExternalId.Kind.PERSON, "hr", "P-1"));
        assertEquals("hr", person.source());
        assertEquals(new PersonName("山田 太郎", "やまだ たろう"), view.names(null));
        assertEquals(new PersonName("Taro Yamada", null), view.names("en-US"));
        assertEquals(NameSource.RECORD, view.nameSource());
        assertEquals(view, service.get(person.id()));
    }

    @Test
    void aPersonWithNoNameOfItsOwnShowsTheNameOfKeycloak() {
        PersonView view = service.create(linked("taro", null));

        assertNull(view.person().names());
        assertEquals(new PersonName("Taro Yamada", null), view.names("ja"));
        assertEquals(NameSource.KEYCLOAK, view.nameSource());
        assertEquals(Map.of(), view.person().attributes());
        // A request with no languages has no names either.
        assertNull(service.create(new PersonValues("hanako", null, Map.of(), null, null, null)).person().names());
    }

    @Test
    void theNameOfTheRecordWinsOverTheNameOfKeycloak() {
        PersonView view = service.create(linked("taro", "山田 太郎"));

        assertEquals("山田 太郎", view.names("en").name());
        assertEquals(NameSource.RECORD, view.nameSource());
    }

    @Test
    void aLinkedPersonCanHaveNoNameAtAll() {
        PersonView view = service.create(linked("nameless", null));

        assertNull(view.names(null));
        assertNull(view.nameSource());
    }

    @Test
    void replacesTheNamesAndTheLinkAndAddsTheIdOfAnotherSystem() {
        String id = service.create(new PersonValues(null, "ja", japanese("山田 太郎"), Map.of("a", 1), "P-1", "hr"))
                .person().id();

        // The person gets an account later.
        PersonView changed = service.replace(id, new PersonValues("taro", "en",
                Map.of("en", new PersonName("Taro", "やまだ")), null, "E-9", "payroll")).view();

        assertEquals("taro", changed.person().userId());
        assertEquals(Localized.ofLanguage("en", new PersonName("Taro", "やまだ")), changed.person().names());
        assertEquals(NameSource.RECORD, changed.nameSource());
        assertEquals(Map.of(), changed.person().attributes());
        assertEquals(Optional.of(id), externalIds.idOf(ExternalId.Kind.PERSON, "hr", "P-1"));
        assertEquals(Optional.of(id), externalIds.idOf(ExternalId.Kind.PERSON, "payroll", "E-9"));
        assertEquals("hr", changed.person().source());

        // With no names of its own, the person shows the name of Keycloak again.
        PersonView nameless = service.replace(id, linked("taro", null)).view();
        assertNull(nameless.person().names());
        assertEquals(NameSource.KEYCLOAK, nameless.nameSource());

        // Keeping the same link is no conflict. Leaving it out removes it.
        assertEquals("taro", service.replace(id, linked("taro", "山田")).view().person().userId());
        assertNull(service.replace(id, named("山田")).view().person().userId());
    }

    @Test
    void aLinkAnUnlinkAndAnotherUserCountUpTheRecordsOfThePersonAndKeepingTheUserDoesNot() {
        String id = service.create(named("山田 太郎")).person().id();
        List<PropagatedChange> records = List.of(new PropagatedChange(DerivedValue.PERIOD_OF_SERVICE_USER_ID, "e1"),
                new PropagatedChange(DerivedValue.REPORTING_LINE_MANAGER_USER_ID, "l1"));
        store.readsOfUser.put(id, records);

        assertEquals(records, service.replace(id, linked("taro", "山田 太郎")).propagated());
        assertEquals(List.of(), service.replace(id, linked("taro", "山田")).propagated());
        assertEquals(records, service.replace(id, linked("hanako", "山田")).propagated());
        assertEquals(records, service.replace(id, named("山田")).propagated());
        assertEquals(List.of(), service.replace(id, named("山田 花子")).propagated());

        assertEquals(List.of(id, id, id), store.countedUp);
    }

    @Test
    void listsEveryoneInPagesOrOnlyThePersonOfAUser() {
        String a = service.create(named("A")).person().id();
        String b = service.create(linked("hanako", null)).person().id();
        String c = service.create(named("C")).person().id();
        List<String> sorted = List.of(a, b, c).stream().sorted().toList();

        assertEquals(sorted, service.list(null, null, null).stream().map(v -> v.person().id()).toList());
        assertEquals(sorted.subList(1, 2),
                service.list(null, 1, 1).stream().map(v -> v.person().id()).toList());
        assertEquals(sorted, service.list(null, 0, 100).stream().map(v -> v.person().id()).toList());
        assertTrue(service.list(null, 0, 0).isEmpty());
        assertEquals(List.of(b), service.list("hanako", null, null).stream().map(v -> v.person().id()).toList());
        assertTrue(service.list("taro", null, null).isEmpty());
        assertEquals(1, service.count("hanako", null, null));
        // The user is one more filter, and the paging values work with it.
        assertTrue(service.list("hanako", "A", null, null, null, null).isEmpty());
        assertEquals(0, service.count("hanako", "A", null));
        assertTrue(service.list("hanako", 1, null).isEmpty());
        assertTrue(service.list("hanako", null, 0).isEmpty());
        assertEquals("invalid.cursor", failure(() -> service.list("hanako", null, null, "!")).errorCode());

        // A cursor goes on after the person that it names.
        assertEquals(sorted.subList(1, 3), service.list(null, null, null, Cursor.encode(Cursor.PEOPLE, sorted.get(0))).stream()
                .map(v -> v.person().id()).toList());
        assertEquals(sorted.subList(2, 3), service.list(null, null, 1, Cursor.encode(Cursor.PEOPLE, sorted.get(1))).stream()
                .map(v -> v.person().id()).toList());
        assertTrue(service.list(null, null, null, Cursor.encode(Cursor.PEOPLE, sorted.get(2))).isEmpty());
        assertEquals("invalid.cursor", failure(() -> service.list(null, null, null, "!")).errorCode());
        assertEquals("invalid.cursor_with_first",
                failure(() -> service.list(null, 1, null, Cursor.encode(Cursor.PEOPLE, sorted.get(0)))).errorCode());
    }

    @Test
    void deletesAPerson() {
        String id = service.create(named("A")).person().id();

        service.delete(id);

        assertEquals("person.not_found", failure(() -> service.get(id)).errorCode());
        assertEquals("person.not_found", failure(() -> service.delete(id)).errorCode());
    }

    @Test
    void findsThePersonOfAUserOrCreatesIt() {
        PersonService.Resolved first = service.forUser("taro");
        PersonService.Resolved second = service.forUser("taro");

        assertEquals("taro", first.person().userId());
        assertEquals(first.person(), first.created().person());
        assertEquals("Taro Yamada", first.created().names(null).name());
        assertEquals(first.person(), second.person());
        assertNull(second.created());
        assertEquals("person.user_unknown", failure(() -> service.forUser("nobody")).errorCode());
        assertEquals("invalid.required", failure(() -> service.forUser(null)).errorCode());
    }

    @Test
    void aPersonWithAPeriodOfServiceCannotBeDeleted() {
        String id = service.forUser("taro").person().id();
        periodsOfService.insertNew(new PeriodOfService("e1", "e1", id, "taro", Employer.legalEntity("employer"),
                ValidPeriod.startingAt(LocalDate.parse("2020-04-01")), null, null, null, null, 1));

        assertEquals("person.in_use", failure(() -> service.delete(id)).errorCode());
    }

    @Test
    void rejectsBadValues() {
        service.create(new PersonValues("taro", null, null, null, "P-1", "hr"));
        String other = service.create(named("Other")).person().id();

        assertEquals("invalid.required", failure(() -> service.create(null)).errorCode());
        assertEquals("invalid.required", failure(() -> service.replace(other, null)).errorCode());
        assertEquals("person.name_required", failure(() -> service.create(named(null))).errorCode());
        assertEquals("person.name_required", failure(() -> service.replace(other, named(null))).errorCode());
        assertEquals("invalid.name", failure(() -> service.create(named("  "))).errorCode());
        assertEquals("person.user_unknown", failure(() -> service.create(linked("nobody", "X"))).errorCode());
        FuhitoException taken = failure(() -> service.create(linked("taro", "X")));
        assertEquals("person.user_taken", taken.errorCode());
        assertEquals("taro", taken.messageParams().get("userId"));
        assertEquals("person.user_taken", failure(() -> service.replace(other, linked("taro", "X"))).errorCode());
        assertEquals("external_id.taken", failure(() -> service.create(withIds("X", "P-1", "hr"))).errorCode());
        assertEquals("invalid.code", failure(() -> service.create(withIds("X", "P-2", "bad source"))).errorCode());
        assertEquals("invalid.language_tag", failure(() -> service.create(new PersonValues(null, "ja",
                Map.of("ja", new PersonName("X", null), "not a tag", new PersonName("X", null)), null, null,
                null))).errorCode());
        assertEquals("invalid.required", failure(() -> service.create(new PersonValues(null, null,
                japanese("X"), null, null, null))).errorCode());
        assertEquals("invalid.primary_language", failure(() -> service.create(new PersonValues("hanako", "en",
                Map.of(), null, null, null))).errorCode());
        assertEquals("invalid.name", failure(() -> service.create(new PersonValues(null, "ja",
                Map.of("ja", new PersonName("X", "x".repeat(256))), null, null, null))).errorCode());
        assertEquals("person.not_found", failure(() -> service.replace("nope", named("X"))).errorCode());
    }

    @Test
    void theSameExternalIdIsFineForAnotherSourceAndNeedsASource() {
        service.create(withIds("A", "P-1", "hr"));

        assertEquals("payroll", service.create(withIds("B", "P-1", "payroll")).person().source());
        assertEquals("invalid.required", failure(() -> service.create(withIds("C", "P-1", null))).errorCode());
        String withSourceOnly = service.create(withIds("D", null, "hr")).person().id();
        assertEquals(List.of(), externalIds.ofResource(ExternalId.Kind.PERSON, withSourceOnly));
    }

    @Test
    void aWriteAsksForTheSystemThatItUses() {
        List<String> asked = new ArrayList<>();
        PersonService checking = service.checking(Guards.NONE.with(asked::add));

        String id = checking.create(withIds("山田 太郎", "P-1", "hr")).person().id();
        checking.create(withIds("佐藤 花子", null, "sheet"));
        checking.create(named("鈴木 一郎"));
        // The stored system and the stored ID use no system.
        checking.replace(id, withIds("山田 次郎", "P-1", "hr"));
        checking.replace(id, withIds("山田 三郎", null, "hr"));
        checking.replace(id, withIds("山田 四郎", "X-9", "payroll"));
        checking.remembering().create(withIds("高橋 五郎", "P-2", "budget"));
        checking.remembering().newPeople((source, value) -> Optional.empty())
                .create(withIds("田中 六郎", "P-3", "ledger"));

        assertEquals(List.of("hr", "sheet", "payroll", "budget", "ledger"), asked);
    }

    @Test
    void aWriteForASystemThatTheCallerMayNotWriteForStoresNothing() {
        PersonService denying = service.checking(Guards.NONE.with(source -> {
            throw new IllegalStateException(source);
        }));
        String id = service.create(withIds("山田 太郎", "P-1", "hr")).person().id();

        assertEquals("hr", assertThrows(IllegalStateException.class,
                () -> denying.create(withIds("佐藤 花子", "P-2", "hr"))).getMessage());
        assertEquals("payroll", assertThrows(IllegalStateException.class,
                () -> denying.replace(id, withIds("山田 次郎", "X-9", "payroll"))).getMessage());

        assertEquals(Optional.empty(), externalIds.findByExternalId(ExternalId.Kind.PERSON, "hr", "P-2"));
        assertEquals(Optional.empty(), externalIds.findByExternalId(ExternalId.Kind.PERSON, "payroll", "X-9"));
        assertEquals("山田 太郎", service.get(id).person().names().byLanguage().get("ja").name());
    }

    @Test
    void aMaskedPersonTakesNoNameNoAttributeAndNoId() {
        String id = service.create(linked("taro", null)).person().id();
        PersonService guarding = service.checking(new MaskedOnly(id).guards());

        assertEquals(id + " names", MaskedOnly.refused(() -> guarding.replace(id, linked("taro", "山田 太郎"))));
        assertEquals(id + " attributes", MaskedOnly.refused(() -> guarding.replace(id,
                new PersonValues("taro", null, null, Map.of("desk", "3F"), null, null))));
        assertEquals(id + " externalId", MaskedOnly.refused(() -> guarding.replace(id,
                new PersonValues("taro", null, null, null, "P-1", "hr"))));
        assertEquals(id + " names", MaskedOnly.refused(
                () -> guarding.remembering().replace(id, linked("taro", "山田 太郎"))));

        // A write that gives none of them passes, and so does a write of another person.
        guarding.replace(id, linked("taro", null));
        String other = guarding.create(named("佐藤 花子")).person().id();
        guarding.replace(other, withIds("佐藤 はな", "P-2", "hr"));
        assertEquals(List.of(), externalIds.ofResource(ExternalId.Kind.PERSON, id));
    }

    @Test
    void noPersonIsMadeForOrLinkedToAUserWhosePersonWasErased() {
        String other = service.create(named("山田 太郎")).person().id();
        String ofHanako = service.create(linked("hanako", "佐藤 花子")).person().id();
        // Every user that is asked for was erased.
        List<String> asked = new ArrayList<>();
        PersonService guarding = service.checking(new Guards(SourceAccess.ANY, MaskedPeople.NONE, RemovedIds.NONE,
                asked::add));

        for (Runnable write : List.<Runnable>of(
                () -> guarding.create(linked("taro", "X")),
                () -> guarding.forUser("taro"),
                () -> guarding.replace(other, linked("taro", "山田 太郎")),
                () -> guarding.remembering().newPeople((source, value) -> Optional.empty())
                        .create(linked("taro", null)))) {
            FuhitoException refused = failure(write);
            assertEquals("person.user_erased", refused.errorCode());
            assertEquals(FuhitoException.Reason.CONFLICT, refused.failureReason());
            assertEquals(Map.of("userId", "taro"), refused.messageParams());
        }
        assertEquals(List.of("taro", "taro", "taro", "taro"), asked);
        assertEquals(Optional.empty(), store.findByUser("taro"));

        // A user that has a person is not asked for. A user that does not exist is unknown first.
        guarding.replace(ofHanako, linked("hanako", "佐藤 はな"));
        assertEquals(ofHanako, guarding.forUser("hanako").person().id());
        assertEquals("person.user_taken", failure(() -> guarding.replace(other, linked("hanako", "X"))).errorCode());
        assertEquals("person.user_unknown", failure(() -> guarding.forUser("nobody")).errorCode());
        assertEquals(List.of("taro", "taro", "taro", "taro"), asked);
    }

    @Test
    void noPersonTakesAnIdThatAMaskOrAnEraseRemoved() {
        String id = service.create(withIds("山田 太郎", "P-2", "hr")).person().id();
        List<String> asked = new ArrayList<>();
        PersonService guarding = service.checking(new Guards(SourceAccess.ANY, MaskedPeople.NONE,
                (source, externalId) -> asked.add(source + " " + externalId) && externalId.equals("P-1"),
                ErasedUsers.NONE));

        for (Runnable write : List.<Runnable>of(
                () -> guarding.create(withIds("佐藤 花子", "P-1", "hr")),
                () -> guarding.replace(id, withIds("山田 太郎", "P-1", "payroll")),
                () -> guarding.remembering().newPeople((source, value) -> Optional.empty())
                        .create(withIds("鈴木 一郎", "P-1", "sheet")))) {
            FuhitoException refused = failure(write);
            assertEquals("external_id.removed", refused.errorCode());
            assertEquals(FuhitoException.Reason.CONFLICT, refused.failureReason());
            assertEquals("P-1", refused.messageParams().get("externalId"));
        }
        assertEquals(List.of("hr P-1", "payroll P-1", "sheet P-1"), asked);

        // The ID that the person has is not asked for, and another ID passes.
        guarding.replace(id, withIds("山田 次郎", "P-2", "hr"));
        guarding.create(withIds("高橋 五郎", "P-3", "hr"));
        assertEquals(List.of("hr P-1", "payroll P-1", "sheet P-1", "hr P-3"), asked);
        assertEquals(Optional.empty(), externalIds.findByExternalId(ExternalId.Kind.PERSON, "hr", "P-1"));
    }
}
