package net.exoego.keycloak.fuhito.jpa;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.store.UserDataMasker;

/**
 * Masks the data of one person in the database of Keycloak.
 */
public class JpaUserDataMasker implements UserDataMasker {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the masker.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaUserDataMasker(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public Optional<Instant> maskedAt(PersonId personId) {
        return em.createQuery("""
                        select m.maskedAt from PersonMaskEntity m where m.realmId = :realmId
                        and m.personId = :personId""", Instant.class)
                .setParameter("realmId", realmId.value())
                .setParameter("personId", personId.value())
                .getResultList().stream()
                .findFirst();
    }

    // The rows of the person are found by IDs alone, for the reason in Rows.inRealm.
    @Override
    public void maskPerson(PersonId personId, Instant now) {
        List<PeriodOfServiceEntity> periodsOfService = em.createQuery("""
                        select e from PeriodOfServiceEntity e where e.personId =
                        :personId""", PeriodOfServiceEntity.class)
                .setParameter("personId", personId.value()).getResultList().stream()
                .filter(Rows.inRealm(realmId, e -> e.realmId)).toList();
        List<String> periodOfServiceIds = new ArrayList<>();
        for (PeriodOfServiceEntity periodOfService : periodsOfService) {
            periodOfServiceIds.add(periodOfService.id);
            periodOfService.staffNumber = null;
            periodOfService.endReasonId = null;
            periodOfService.countUp();
        }
        em.createQuery("select m from EmploymentEntity m where m.personId = :personId", EmploymentEntity.class)
                .setParameter("personId", personId.value()).getResultList().stream()
                .filter(Rows.inRealm(realmId, m -> m.realmId))
                .forEach(employment -> employment.staffNumber = null);
        List<String> assignmentIds = new ArrayList<>();
        if (!periodOfServiceIds.isEmpty()) {
            em.createQuery(QueryText.ofTemplate("select t from PeriodOfServiceTermsEntity t where %s",
                    ManyIds.isOneOf("t.periodOfServiceId", "ids")).toQueryString(), PeriodOfServiceTermsEntity.class)
                    .setParameter("ids", ManyIds.arrayOf(periodOfServiceIds)).getResultList().stream()
                    .filter(Rows.inRealm(realmId, t -> t.realmId))
                    .forEach(terms -> {
                        terms.attributes = new LinkedHashMap<>();
                        terms.leaveReasonId = null;
                    });
            em.createQuery(QueryText.ofTemplate("select a from AssignmentEntity a where %s",
                    ManyIds.isOneOf("a.periodOfServiceId", "ids")).toQueryString(), AssignmentEntity.class)
                    .setParameter("ids", ManyIds.arrayOf(periodOfServiceIds)).getResultList().stream()
                    .filter(Rows.inRealm(realmId, a -> a.realmId))
                    .forEach(row -> {
                        assignmentIds.add(row.assignmentId);
                        row.attributes = new LinkedHashMap<>();
                    });
            assignmentIds.stream().distinct().forEach(id -> Versions.countUpAssignment(em, realmId, id));
        }
        List<String> qualificationIds = new ArrayList<>();
        for (QualificationEntity qualification : em.createQuery("""
                        select q from QualificationEntity q where q.personId = :personId""", QualificationEntity.class)
                .setParameter("personId", personId.value()).getResultList().stream()
                .filter(Rows.inRealm(realmId, q -> q.realmId)).toList()) {
            qualificationIds.add(qualification.id);
            qualification.number = null;
            qualification.attributes = new LinkedHashMap<>();
            qualification.countUp();
        }
        PersonEntity person = Rows.requireInRealm(em, PersonEntity.class, personId.value(), realmId,
                found -> found.realmId);
        PersonNames.replaceNames(em, realmId, personId, null);
        person.attributes = new LinkedHashMap<>();
        person.countUp();
        new JpaRemovedIds(em, realmId).rememberIdsOf(personId);
        removeExternalIds("PERSON", List.of(personId.value()));
        removeExternalIds("PERIOD_OF_SERVICE", periodOfServiceIds);
        removeExternalIds("ASSIGNMENT", assignmentIds);
        removeExternalIds("QUALIFICATION", qualificationIds);
        // The lines and the roles keep their values, so only those that lose an ID are written.
        removeExternalIds("REPORTING_LINE", lineIds(personId, assignmentIds))
                .forEach(id -> Versions.countUpReportingLine(em, realmId, id));
        removeExternalIds("UNIT_ROLE", roleIds(periodOfServiceIds))
                .forEach(id -> Versions.countUpUnitRole(em, realmId, id));

        if (maskedAt(personId).isEmpty()) {
            PersonMaskEntity mark = new PersonMaskEntity();
            mark.id = UUID.randomUUID().toString();
            mark.realmId = realmId.value();
            mark.personId = personId.value();
            mark.maskedAt = now;
            em.persist(mark);
        }
        em.flush();
    }

    @Override
    public boolean unmaskPerson(PersonId personId) {
        int removed = em.createQuery("""
                        delete from PersonMaskEntity m where m.realmId = :realmId and m.personId = :personId""")
                .setParameter("realmId", realmId.value())
                .setParameter("personId", personId.value())
                .executeUpdate();
        if (removed > 0) {
            Rows.requireInRealm(em, PersonEntity.class, personId.value(), realmId, found -> found.realmId).countUp();
            em.flush();
        }
        return removed > 0;
    }

    // Lines where the person is the manager, and lines where the person reports. Each read takes its own index.
    private List<String> lineIds(PersonId personId, List<String> assignmentIds) {
        Set<String> ids = new LinkedHashSet<>();
        em.createQuery("""
                        select l.realmId, l.id from ReportingLineEntity l where l.managerPersonId = :personId""",
                        Object[].class)
                .setParameter("personId", personId.value()).getResultList().stream()
                .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                .forEach(row -> ids.add((String) row[1]));
        if (!assignmentIds.isEmpty()) {
            em.createQuery(QueryText.ofTemplate("select l.realmId, l.id from ReportingLineEntity l where %s",
                    ManyIds.isOneOf("l.assignmentId", "ids")).toQueryString(), Object[].class)
                    .setParameter("ids", ManyIds.arrayOf(assignmentIds)).getResultList().stream()
                    .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                    .forEach(row -> ids.add((String) row[1]));
        }
        return List.copyOf(ids);
    }

    private List<String> roleIds(List<String> periodOfServiceIds) {
        if (periodOfServiceIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select r.id from UnitRoleEntity r where r.realmId = :realmId
                        and %s""", ManyIds.isOneOf("r.periodOfServiceId", "ids")).toQueryString(), String.class)
                .setParameter("realmId", realmId.value()).setParameter("ids", ManyIds.arrayOf(periodOfServiceIds))
                .getResultList();
    }

    // The IDs that systems have for the records of the person can identify the person too.
    private Set<String> removeExternalIds(String kind, List<String> resourceIds) {
        if (resourceIds.isEmpty()) {
            return Set.of();
        }
        Set<String> owners = new LinkedHashSet<>();
        em.createQuery(QueryText.ofTemplate("""
                        select x from ExternalIdEntity x where x.realmId = :realmId and x.kind = :kind
                        and %s""", ManyIds.isOneOf("x.resourceId", "ids")).toQueryString(), ExternalIdEntity.class)
                .setParameter("realmId", realmId.value()).setParameter("kind", kind)
                .setParameter("ids", ManyIds.arrayOf(resourceIds))
                .getResultList()
                .forEach(row -> {
                    owners.add(row.resourceId);
                    em.remove(row);
                });
        return owners;
    }
}
