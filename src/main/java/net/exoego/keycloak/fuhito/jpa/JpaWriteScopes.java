package net.exoego.keycloak.fuhito.jpa;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.store.WriteScopes;

/**
 * Finds the stored resources that a write changes, in the database of Keycloak.
 */
public class JpaWriteScopes implements WriteScopes {

    // The conditions on a period of service e that name the periods of service of a scope.
    private static final String OF_PERSON = "e.personId = :id";
    private static final String ONE = "e.id = :id";
    private static final String OF_EMPLOYER = "e.employerId = :id";
    private static final String OF_ASSIGNMENT = "e.id in (select b.periodOfServiceId from AssignmentEntity b "
            + "where b.assignmentId = :id)";

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the finder.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaWriteScopes(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public Map<String, Set<String>> personData(PersonId personId) {
        Map<String, Set<String>> all = periodsOfService(OF_PERSON, ExtensionId.textOf(personId));
        if (personId != null) {
            all.put("people", Set.of(personId.value()));
            all.put("qualifications", idsByQuery("""
                    select q.realmId, q.id from QualificationEntity q where q.personId = :id""", personId.value()));
            all.get("reporting-lines").addAll(idsByQuery("""
                    select l.realmId, l.id from ReportingLineEntity l where l.managerPersonId = :id""",
                    personId.value()));
        }
        return all;
    }

    // The key of the person has the realm and the user.
    @Override
    public Map<String, Set<String>> userData(UserId userId) {
        Map<String, Set<String>> all = new HashMap<>();
        if (userId == null) {
            return all;
        }
        em.createQuery("select p.id from PersonEntity p where p.realmId = :realmId and p.userId = :id", String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("id", userId.value())
                .getResultList()
                .forEach(personId -> personData(new PersonId(personId)).forEach((collection, ids) -> all
                        .computeIfAbsent(collection, any -> new HashSet<>()).addAll(ids)));
        return all;
    }

    @Override
    public Optional<UserId> userOfPerson(PersonId personId) {
        return em.createQuery("""
                        select p.userId from PersonEntity p where p.realmId = :realmId and p.id = :id
                        and p.userId is not null""", String.class)
                .setParameter("realmId", realmId.value())
                .setParameter("id", personId.value())
                .getResultList().stream()
                .findFirst()
                .map(UserId::new);
    }

    @Override
    public Map<String, Set<String>> periodOfService(PeriodOfServiceId periodOfServiceId) {
        return periodsOfService(ONE, periodOfServiceId.value());
    }

    @Override
    public Map<String, Set<String>> periodsOfEmployer(OrgUnitId employerId) {
        return periodsOfService(OF_EMPLOYER, ExtensionId.textOf(employerId));
    }

    @Override
    public Map<String, Set<String>> assignmentsOfPerson(PeriodOfServiceId periodOfServiceId) {
        return Map.of("assignments", idsByQuery(ofPeople(ONE), periodOfServiceId.value()));
    }

    @Override
    public Map<String, Set<String>> assignmentsBeside(AssignmentId assignmentId) {
        return Map.of("assignments", idsByQuery(ofPeople(OF_ASSIGNMENT), assignmentId.value()));
    }

    // The assignments of every period of service of the people of the periods of service that a condition names.
    private static String ofPeople(String condition) {
        return """
                select distinct a.realmId, a.assignmentId from AssignmentEntity a where a.periodOfServiceId in
                (select p.id from PeriodOfServiceEntity p where p.personId in
                (select e.personId from PeriodOfServiceEntity e where %s))""".formatted(condition);
    }

    // Each condition is one of the fixed texts above.
    private Map<String, Set<String>> periodsOfService(String condition, String id) {
        String periodsOfService = "select e.id from PeriodOfServiceEntity e where " + condition;
        String assignments = "select a.assignmentId from AssignmentEntity a where a.periodOfServiceId in ("
                + periodsOfService + ")";
        Map<String, Set<String>> all = new HashMap<>();
        all.put("periods-of-service",
                idsByQuery("select e.realmId, e.id from PeriodOfServiceEntity e where " + condition, id));
        all.put("people",
                idsByQuery("select e.realmId, e.personId from PeriodOfServiceEntity e where " + condition, id));
        all.put("assignments", idsByQuery(ofPeople(condition), id));
        all.put("unit-roles", idsByQuery("select r.realmId, r.id from UnitRoleEntity r "
                + "where r.periodOfServiceId in (" + periodsOfService + ")", id));
        all.put("reporting-lines", idsByQuery("select l.realmId, l.id from ReportingLineEntity l "
                + "where l.assignmentId in (" + assignments + ")", id));
        return all;
    }

    // Each query finds the realm and the ID of its rows by an ID alone, for the reason in Rows.inRealm.
    private Set<String> idsByQuery(String query, String id) {
        if (id == null) {
            return new HashSet<>();
        }
        return em.createQuery(query, Object[].class)
                .setParameter("id", id)
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                .map(row -> (String) row[1])
                .collect(Collectors.toCollection(HashSet::new));
    }
}
