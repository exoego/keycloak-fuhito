package net.exoego.keycloak.fuhito.jpa;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.DerivedValue;
import net.exoego.keycloak.fuhito.domain.KeycloakId;
import net.exoego.keycloak.fuhito.domain.Localized;
import net.exoego.keycloak.fuhito.domain.Person;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.PersonName;
import net.exoego.keycloak.fuhito.domain.PropagatedChange;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.PersonStore;

/**
 * Stores the people of one realm in the database of Keycloak.
 */
public class JpaPersonStore implements PersonStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaPersonStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public Optional<Person> findById(PersonId id) {
        return findEntity(id.value()).map(entity -> withNames(em, realmId, List.of(entity)).getFirst());
    }

    @Override
    public Optional<Person> findByUser(UserId userId) {
        return withNames(em, realmId, em.createQuery("""
                        select p from PersonEntity p where p.realmId = :realmId
                        and p.userId = :userId""", PersonEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("userId", userId.value())
                .getResultList())
                .stream()
                .findFirst();
    }

    /**
     * Tells whether a user has a person that {@link ReadLimit} hides.
     *
     * @param userId the ID of the Keycloak user
     * @return true when the realm has a person of the user, and the caller may not read that person
     */
    public boolean hidesPersonOf(UserId userId) {
        return ReadLimit.isLimited(em) && findByUser(userId).isEmpty()
                && ReadLimit.readHiddenToo(em, () -> findByUser(userId)).isPresent();
    }

    // The people are found by their IDs alone, for the reason in Rows.inRealm.
    @Override
    public List<Person> findAll(Collection<PersonId> ids) {
        return ids.isEmpty() ? List.of() : withNames(em, realmId, em.createQuery(
                        QueryText.ofTemplate("select p from PersonEntity p where %s", ManyIds.isOneOf("p.id", "ids")).toQueryString(),
                        PersonEntity.class)
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, p -> p.realmId))
                .toList());
    }

    @Override
    public List<Person> findByUsers(Collection<UserId> userIds) {
        return userIds.isEmpty() ? List.of() : withNames(em, realmId, em.createQuery(QueryText.ofTemplate("""
                        select p from PersonEntity p where p.realmId = :realmId and %s""",
                        ManyIds.isOneOf("p.userId", "ids")).toQueryString(), PersonEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOfKeycloakIds(userIds))
                .getResultList());
    }

    @Override
    public List<Person> searchPage(UserId userId, String text, StaffNumber staffNumber, String afterId, int first,
            int max) {
        return withNames(em, realmId, searchQuery(userId, text, staffNumber, afterId, false, PersonEntity.class)
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList());
    }

    @Override
    public long countMatching(UserId userId, String text, StaffNumber staffNumber) {
        return searchQuery(userId, text, staffNumber, null, true, Long.class).getSingleResult();
    }

    private <T> TypedQuery<T> searchQuery(UserId userId, String text, StaffNumber staffNumber, String afterId,
            boolean count, Class<T> type) {
        // A search by a user or a staff number finds its people by these.
        boolean textAlone = text != null && userId == null && staffNumber == null;
        QueryText query = QueryText.ofConstant(count ? "select count(p)" : "select p")
                .followedBy(" from PersonEntity p where ")
                .followedBy(textAlone ? Rows.ofPage("p.realmId") : QueryText.ofConstant("p.realmId = :realmId"));
        if (userId != null) {
            query = query.followedBy(" and p.userId = :userId");
        }
        if (afterId != null) {
            query = query.followedBy(" and p.id > :afterId");
        }
        if (text != null) {
            // A person with a Keycloak user often has no name of its own, and takes the name of the user.
            // The username and the email stay out. No read of a person has them, and a count would tell them
            // one letter at a time to a caller that Keycloak does not let view users.
            // The realm of the names lets PostgreSQL take IDX_FUHITO_PERSON_NAME_REALM. Without it, a search read the
            // names of every realm. With "exists" in place of "in", PostgreSQL took the count for so costly that it
            // compiled it, which took 100 ms in a realm of any size.
            query = query.followedBy("""
                     and (p.id in (select n.personId from PersonNameEntity n where (n.realmId || '') = :realmId
                    and (lower(n.name) like :text escape '!' or lower(n.phoneticName) like :text escape '!'))
                    or p.userId in (select u.id from UserEntity u where u.realmId = :realmId
                    and (lower(u.firstName) like :text escape '!' or lower(u.lastName) like :text escape '!')))""");
        }
        if (staffNumber != null) {
            query = query.followedBy("""
                     and exists (select 1 from EmploymentEntity m where m.realmId = :realmId
                    and m.personId = p.id and m.staffNumber = :staffNumber)""");
        }
        if (!count) {
            query = query.followedBy(" order by p.id");
        }
        TypedQuery<T> typed = em.createQuery(query.toQueryString(), type)
                .setParameter("realmId", realmId.value());
        if (userId != null) {
            typed.setParameter("userId", userId.value());
        }
        if (afterId != null) {
            typed.setParameter("afterId", afterId);
        }
        if (text != null) {
            typed.setParameter("text", "%" + text.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%")
                    .replace("_", "!_") + "%");
        }
        if (staffNumber != null) {
            typed.setParameter("staffNumber", staffNumber.value());
        }
        return typed;
    }

    @Override
    public List<Person> listPage(String afterId, int first, int max) {
        // The cursor makes the database start in the index at the ID, so a late page costs as much as the first.
        var query = em.createQuery(QueryText.ofTemplate("select p from PersonEntity p where %s%s order by p.id",
                Rows.ofPage("p.realmId"), QueryText.ofConstant(afterId == null ? "" : " and p.id > :afterId")).toQueryString(),
                PersonEntity.class);
        if (afterId != null) {
            query.setParameter("afterId", afterId);
        }
        return withNames(em, realmId, query.setParameter("realmId", realmId.value())
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList());
    }

    @Override
    public void insertNew(Person person) {
        PersonEntity entity = new PersonEntity();
        entity.id = person.id().value();
        entity.realmId = realmId.value();
        entity.source = SourceSystem.textOf(person.source());
        entity.version = person.version();
        entity.counted = true;
        copyToEntity(person, entity);
        em.persist(entity);
        PersonNames.insertNames(em, realmId, person.id(), person.names());
    }

    @Override
    public void updateExisting(Person person) {
        PersonEntity entity = findEntity(person.id().value()).orElseThrow();
        copyToEntity(person, entity);
        PersonNames.replaceNames(em, realmId, person.id(), person.names());
        entity.countUp();
    }

    @Override
    public void deleteById(PersonId id) {
        findEntity(id.value()).ifPresent(entity -> {
            ExternalIds.deleteOf(em, realmId, "PERSON", id.value());
            PersonNames.replaceNames(em, realmId, id, null);
            em.remove(entity);
        });
    }

    // The rows of the person are found by IDs alone, for the reason in Rows.inRealm.
    @Override
    public List<PropagatedChange> countUpReadsOfUser(PersonId personId) {
        List<PropagatedChange> changed = new ArrayList<>();
        List<String> periodOfServiceIds = new ArrayList<>();
        for (PeriodOfServiceEntity periodOfService : ofPerson(
                QueryText.ofConstant("select e from PeriodOfServiceEntity e where e.personId = :personId"),
                PeriodOfServiceEntity.class, personId, e -> e.realmId)) {
            periodOfService.countUp();
            periodOfServiceIds.add(periodOfService.id);
            changed.add(new PropagatedChange(DerivedValue.PERIOD_OF_SERVICE_USER_ID, periodOfService.id));
        }
        if (!periodOfServiceIds.isEmpty()) {
            Set<String> assignmentIds = em.createQuery(QueryText.ofTemplate("""
                            select a.realmId, a.assignmentId from AssignmentEntity a where %s""",
                            ManyIds.isOneOf("a.periodOfServiceId", "ids")).toQueryString(), Object[].class)
                    .setParameter("ids", ManyIds.arrayOf(periodOfServiceIds)).getResultList().stream()
                    .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                    .map(row -> (String) row[1])
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            Versions.countUpAssignments(em, realmId, assignmentIds);
            assignmentIds.forEach(id -> changed.add(new PropagatedChange(DerivedValue.ASSIGNMENT_USER_ID, id)));
            em.createQuery(QueryText.ofTemplate("""
                            select r from UnitRoleEntity r where r.realmId = :realmId and %s""",
                            ManyIds.isOneOf("r.periodOfServiceId", "ids")).toQueryString(), UnitRoleEntity.class)
                    .setParameter("realmId", realmId.value()).setParameter("ids", ManyIds.arrayOf(periodOfServiceIds))
                    .getResultList()
                    .forEach(role -> {
                        role.countUp();
                        changed.add(new PropagatedChange(DerivedValue.UNIT_ROLE_USER_ID, role.id));
                    });
        }
        for (QualificationEntity qualification : ofPerson(
                QueryText.ofConstant("select q from QualificationEntity q where q.personId = :personId"), QualificationEntity.class,
                personId, q -> q.realmId)) {
            qualification.countUp();
            changed.add(new PropagatedChange(DerivedValue.QUALIFICATION_USER_ID, qualification.id));
        }
        for (ReportingLineEntity line : ofPerson(
                QueryText.ofConstant("select l from ReportingLineEntity l where l.managerPersonId = :personId"), ReportingLineEntity.class,
                personId, l -> l.realmId)) {
            line.countUp();
            changed.add(new PropagatedChange(DerivedValue.REPORTING_LINE_MANAGER_USER_ID, line.id));
        }
        return changed;
    }

    private <T> List<T> ofPerson(QueryText query, Class<T> type, PersonId personId, Function<T, String> realmOf) {
        return em.createQuery(query.toQueryString(), type)
                .setParameter("personId", personId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, realmOf))
                .toList();
    }

    // The realm filter keeps one realm from reaching the rows of another by ID.
    private Optional<PersonEntity> findEntity(String id) {
        PersonEntity entity = Rows.findByKey(em, PersonEntity.class, id);
        return entity != null && entity.realmId.equals(realmId.value()) ? Optional.of(entity) : Optional.empty();
    }

    private static void copyToEntity(Person person, PersonEntity entity) {
        entity.userId = KeycloakId.textOf(person.userId());
        entity.attributes = person.attributes();
    }

    /**
     * Reads the names of people in one query, and gives each person its names.
     *
     * @param em the entity manager
     * @param realmId the ID of the realm
     * @param entities the rows of the people
     * @return the people in the same order
     */
    static List<Person> withNames(EntityManager em, RealmId realmId, List<PersonEntity> entities) {
        Map<PersonId, Localized<PersonName>> names = PersonNames.readByIds(em, realmId,
                entities.stream().map(e -> new PersonId(e.id)).toList());
        return entities.stream()
                .map(e -> {
                    PersonId id = new PersonId(e.id);
                    return new Person(id, StoredIds.userId(e.userId), names.get(id), e.attributes,
                            SourceSystem.ofStored(e.source), e.version);
                })
                .toList();
    }
}
