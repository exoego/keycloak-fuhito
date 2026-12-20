package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import net.exoego.keycloak.fuhito.domain.AttributeDefinition;
import net.exoego.keycloak.fuhito.domain.Checks;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.IdKind;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.Qualification;
import net.exoego.keycloak.fuhito.domain.QualificationId;
import net.exoego.keycloak.fuhito.domain.RefItem;
import net.exoego.keycloak.fuhito.domain.RefItemId;
import net.exoego.keycloak.fuhito.domain.RefKind;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.ExternalIdStore;
import net.exoego.keycloak.fuhito.store.PersonStore;
import net.exoego.keycloak.fuhito.store.QualificationStore;
import net.exoego.keycloak.fuhito.store.RefItemStore;
import net.exoego.keycloak.fuhito.store.UserDirectory;

/**
 * Operations on the qualifications of one realm.
 */
public class QualificationService {

    private final QualificationStore store;
    private final ExternalIdWrites<QualificationId> externalIds;
    private final RefItemStore refItems;
    private final PersonStore people;
    private final UserDirectory users;
    private final Clock clock;
    private final AttributeRules attributeRules;
    private final ExternalIdStore externalIdStore;
    private final Guards guards;

    /**
     * Creates the service.
     *
     * @param store the storage of qualifications of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param refItems the storage of reference items of the realm
     * @param people the storage of people of the realm
     * @param users the users of the realm
     * @param clock the clock that decides what "today" is
     */
    public QualificationService(QualificationStore store, ExternalIdStore externalIds, RefItemStore refItems,
            PersonStore people, UserDirectory users, Clock clock) {
        this(store, externalIds, refItems, people, users, clock, AttributeRules.NONE);
    }

    /**
     * Creates the service with a check of free attributes.
     *
     * @param store the storage of qualifications of the realm
     * @param externalIds the storage of the IDs that systems have for the resources of the realm
     * @param refItems the storage of reference items of the realm
     * @param people the storage of people of the realm
     * @param users the users of the realm
     * @param clock the clock that decides what "today" is
     * @param attributeRules the check of free attributes against the definitions of the realm
     */
    public QualificationService(QualificationStore store, ExternalIdStore externalIds, RefItemStore refItems,
            PersonStore people, UserDirectory users, Clock clock, AttributeRules attributeRules) {
        this(store, externalIds, refItems, people, users, clock, attributeRules, Guards.NONE);
    }

    private QualificationService(QualificationStore store, ExternalIdStore externalIds, RefItemStore refItems,
            PersonStore people, UserDirectory users, Clock clock, AttributeRules attributeRules,
            Guards guards) {
        this.guards = guards;
        this.attributeRules = attributeRules;
        this.people = people;
        this.store = store;
        this.externalIdStore = externalIds;
        this.externalIds = new ExternalIdWrites<>(externalIds, IdKind.QUALIFICATION, guards);
        this.refItems = refItems;
        this.users = users;
        this.clock = clock;
    }

    /**
     * Returns the same operations with the checks of a caller.
     *
     * @param checks the checks of a write
     * @return the operations
     */
    public QualificationService withGuards(Guards checks) {
        return new QualificationService(store, externalIdStore, refItems, people, users, clock, attributeRules,
                checks);
    }

    /**
     * Returns the check of free attributes of these operations, so that an import checks the names of a row with it.
     *
     * @return the check
     */
    AttributeRules attributeRules() {
        return attributeRules;
    }

    /**
     * Adds a qualification of a person. A person can hold many, and the same kind more than once.
     *
     * @param request the values of the request. The qualification keeps the source as the system that made it.
     * @return the new qualification
     * @throws FuhitoException when a value is bad, the person does not exist, or the external ID belongs to another
     *         qualification
     */
    public QualificationView addQualification(QualificationValues request) {
        Checks.requiredValue("body", request);
        PersonId personId = Checks.requiredValue("personId", request.personId());
        Person person = people.findById(personId).orElseThrow(
                () -> FuhitoException.invalidValue("qualification.person_unknown", Map.of("personId", personId)));
        ExternalIdRow.Pair externalId = externalIds.checkPair(null, request.source(), request.externalId());
        Qualification qualification = checkedQualification(ExtensionId.randomId(QualificationId::new), person, request,
                null,
                request.source(), 1);
        guards.masked().requireNone(personId, "externalId", externalId);
        store.insertNew(qualification);
        externalIds.storePair(qualification.id(), externalId);
        return toView(qualification);
    }

    /**
     * Replaces the kind, the number, the dates, and the attributes of a qualification. An external ID of the
     * request is stored as the ID that the system of its source has for the qualification. The qualification keeps
     * the system that made it.
     *
     * @param id the ID
     * @param request the new values
     * @return the changed qualification
     * @throws FuhitoException when the qualification does not exist, a value is bad, or the external ID belongs to
     *         another qualification
     */
    public QualificationView replaceQualification(QualificationId id, QualificationValues request) {
        Checks.requiredValue("body", request);
        Qualification current = getQualification(id).qualification();
        ExternalIdRow.Pair externalId = externalIds.checkPair(id, request.source(), request.externalId());
        store.updateExisting(checkedQualification(id,
                new Person(current.personId(), current.userId(), null, Map.of(), null, 0),
                request, current.kindId(), current.source(), current.version()));
        externalIds.storePair(id, externalId);
        return getQualification(id);
    }

    /**
     * Returns a qualification.
     *
     * @param id the ID
     * @return the qualification
     * @throws FuhitoException when the realm has no such qualification
     */
    public QualificationView getQualification(QualificationId id) {
        return store.findById(id).map(this::toView)
                .orElseThrow(() -> FuhitoException.notFound("qualification.not_found", Map.of("id", id)));
    }

    /**
     * Finds a qualification.
     *
     * @param id the ID
     * @return the qualification, or empty when the realm has no such qualification
     */
    public Optional<QualificationView> findQualification(QualificationId id) {
        return store.findById(id).map(this::toView);
    }

    /**
     * Deletes a qualification.
     *
     * @param id the ID
     * @throws FuhitoException when the qualification does not exist
     */
    public void deleteQualification(QualificationId id) {
        getQualification(id);
        store.deleteById(id);
    }

    /**
     * Lists the qualifications of a user, oldest first.
     *
     * @param userId the ID of the user
     * @param asOf the date, or null for today. It must be null when {@code all} is true.
     * @param all true to return every qualification, expired ones and future ones included
     * @return the qualifications
     * @throws FuhitoException when the request gives a date and {@code all}, or the user does not exist
     */
    public List<QualificationView> ofUser(UserId userId, LocalDate asOf, boolean all) {
        LocalDate date = dateOrToday(asOf, all);
        if (!users.isKnown(userId)) {
            throw FuhitoException.notFound("user.not_found", Map.of("userId", userId));
        }
        return toViews(store.findByUser(userId).stream()
                .filter(qualification -> all || qualification.period().containsDate(date))
                .toList());
    }

    /**
     * Lists the qualifications of a person, oldest first.
     *
     * @param personId the ID of the person
     * @param asOf the date, or null for today. It must be null when {@code all} is true.
     * @param all true to return every qualification, expired ones and future ones included
     * @return the qualifications
     * @throws FuhitoException when the request gives a date and {@code all}
     */
    public List<QualificationView> ofPerson(PersonId personId, LocalDate asOf, boolean all) {
        LocalDate date = dateOrToday(asOf, all);
        return toViews(store.findByPerson(personId).stream()
                .filter(qualification -> all || qualification.period().containsDate(date))
                .toList());
    }

    // With all, every date counts, so a date of the request would be dropped.
    private LocalDate dateOrToday(LocalDate asOf, boolean all) {
        if (asOf != null && all) {
            throw FuhitoException.invalidValue("invalid.not_together", Map.of("field", "asOf", "otherField", "all"));
        }
        return asOf == null ? LocalDate.now(clock) : asOf;
    }

    private Qualification checkedQualification(QualificationId id, Person person, QualificationValues request,
            RefItemId currentKindId, SourceSystem source, long version) {
        String kind = Checks.requiredValue("kind", request.kind());
        // A qualification may keep a kind that was deactivated after it got it.
        RefItemId kindId = refItems.findByCode(RefKind.QUALIFICATION, kind)
                .filter(item -> item.active() || item.id().equals(currentKindId))
                .map(RefItem::id)
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", RefKind.QUALIFICATION.name(), "code", kind)));
        ValidPeriod period = Checks.validPeriod(Checks.requiredValue("validFrom", request.validFrom()),
                request.validTo());
        Qualification qualification = new Qualification(id, person.id(), person.userId(), kindId,
                Checks.optionalName("number", request.number()), period,
                attributeRules.checkAttributes(AttributeDefinition.Target.QUALIFICATION, request.attributes()), source,
                version);
        guards.masked().requireNone(person.id(), "number", qualification.number());
        guards.masked().requireNone(person.id(), "attributes", qualification.attributes());
        return qualification;
    }

    /**
     * Lists a page of the qualifications of a kind or of a date, by ID.
     *
     * @param kind the code of the kind to keep, or null for every kind
     * @param asOf a date on which the qualification holds, or null for every date
     * @param page the part of the list to return
     * @param after the cursor after which the page starts, or null
     * @return the qualifications of the page
     * @throws FuhitoException when a value is bad or the kind is unknown
     */
    public List<QualificationView> listQualifications(String kind, LocalDate asOf, Page page, String after) {
        String afterId = after == null ? null : Cursor.decodeValues(Cursor.QUALIFICATIONS, after).getFirst();
        return toViews(store.searchPage(toSearch(kind, asOf), afterId, page.first(), page.max()));
    }

    /**
     * Counts the qualifications of a kind or of a date.
     *
     * @param kind the code of the kind to keep, or null for every kind
     * @param asOf a date on which the qualification holds, or null for every date
     * @return the number of qualifications
     * @throws FuhitoException when a value is bad or the kind is unknown
     */
    public long countQualifications(String kind, LocalDate asOf) {
        return store.countMatching(toSearch(kind, asOf));
    }

    private QualificationStore.QualificationFilter toSearch(String kind, LocalDate asOf) {
        RefItemId kindId = kind == null ? null : refItems.findByCode(RefKind.QUALIFICATION, kind)
                .map(RefItem::id)
                .orElseThrow(() -> FuhitoException.invalidValue("ref_item.unknown",
                        Map.of("kind", RefKind.QUALIFICATION.name(), "code", kind)));
        return new QualificationStore.QualificationFilter(kindId, asOf);
    }

    private QualificationView toView(Qualification qualification) {
        return toViews(List.of(qualification)).getFirst();
    }

    private List<QualificationView> toViews(List<Qualification> qualifications) {
        Map<RefItemId, String> codes = refItems.codesOf(qualifications.stream()
                .map(Qualification::kindId)
                .collect(Collectors.toSet()));
        return qualifications.stream()
                .map(qualification -> new QualificationView(qualification, codes.get(qualification.kindId())))
                .toList();
    }
}
