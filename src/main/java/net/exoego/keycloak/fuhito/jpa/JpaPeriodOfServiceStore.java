package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.EmploymentStatus;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.PeriodOfService;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceId;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTerms;
import net.exoego.keycloak.fuhito.domain.PeriodOfServiceTermsId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.SourceSystem;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.domain.UserId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;

/**
 * Stores the periods of service of one realm in the database of Keycloak.
 */
public class JpaPeriodOfServiceStore implements PeriodOfServiceStore {

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaPeriodOfServiceStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public Optional<PeriodOfService> findById(PeriodOfServiceId id) {
        PeriodOfServiceEntity entity = Rows.findByKey(em, PeriodOfServiceEntity.class, id.value());
        // The realm filter keeps one realm from reaching the rows of another by ID.
        return entity != null && entity.realmId.equals(realmId.value())
                ? Optional.of(toDomain(entity)) : Optional.empty();
    }

    @Override
    public List<Employment> employmentsWithStaffNumbers(Collection<StaffNumber> staffNumbers) {
        if (staffNumbers.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("select m from EmploymentEntity m where m.realmId = :realmId and %s",
                ManyIds.isOneOf("m.staffNumber", "staffNumbers")).toQueryString(), EmploymentEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("staffNumbers", ManyIds.arrayOf(staffNumbers.stream().map(StaffNumber::value).toList()))
                .getResultList().stream()
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    @Override
    public List<Employment> findEmployments(Collection<EmploymentId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("select m from EmploymentEntity m where %s",
                ManyIds.isOneOf("m.id", "ids")).toQueryString(),
                        EmploymentEntity.class)
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, m -> m.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    @Override
    public void insertEmployments(List<Employment> employments) {
        for (Employment employment : employments) {
            EmploymentEntity entity = new EmploymentEntity();
            entity.id = employment.id().value();
            entity.realmId = realmId.value();
            entity.personId = employment.personId().value();
            entity.employerId = ExtensionId.textOf(employment.employer().legalEntityId());
            entity.externalEmployerId = ExtensionId.textOf(employment.employer().externalEmployerId());
            entity.staffNumber = StaffNumber.textOf(employment.staffNumber());
            em.persist(entity);
        }
        // The periods of service refer to these.
        em.flush();
    }

    // A page of the whole realm takes the index of the export, for the reason in Rows.ofPage.
    private <T> TypedQuery<T> employmentsQuery(EmploymentSearch search, String afterId, boolean count,
            Class<T> type) {
        boolean wholeRealm = search.staffNumber() == null && search.employerId() == null
                && search.externalEmployerId() == null && search.personId() == null;
        QueryText text = QueryText.ofConstant(count ? "select count(m) from EmploymentEntity m where "
                        : "select m from EmploymentEntity m where ")
                .followedBy(wholeRealm && !count ? Rows.ofPage("m.realmId")
                        : QueryText.ofConstant("m.realmId = :realmId"))
                .followedBy(search.staffNumber() == null ? "" : " and m.staffNumber = :staffNumber")
                .followedBy(search.employerId() == null ? "" : " and m.employerId = :employerId")
                .followedBy(search.externalEmployerId() == null ? ""
                        : " and m.externalEmployerId = :externalEmployerId")
                .followedBy(search.personId() == null ? "" : " and m.personId = :personId")
                .followedBy(afterId == null ? "" : " and m.id > :afterId")
                .followedBy(count ? "" : " order by m.id");
        Map<String, String> values = new LinkedHashMap<>();
        values.put("staffNumber", StaffNumber.textOf(search.staffNumber()));
        values.put("employerId", ExtensionId.textOf(search.employerId()));
        values.put("externalEmployerId", ExtensionId.textOf(search.externalEmployerId()));
        values.put("personId", ExtensionId.textOf(search.personId()));
        values.put("afterId", afterId);
        values.values().removeIf(Objects::isNull);
        TypedQuery<T> query = em.createQuery(text.toQueryString(), type).setParameter("realmId", realmId.value());
        values.forEach(query::setParameter);
        return query;
    }

    @Override
    public List<Employment> searchEmployments(EmploymentSearch search, String afterId, int first, int max) {
        return employmentsQuery(search, afterId, false, EmploymentEntity.class)
                .setFirstResult(first).setMaxResults(max).getResultList().stream()
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    @Override
    public long countEmployments(EmploymentSearch search) {
        return employmentsQuery(search, null, true, Long.class).getSingleResult();
    }

    @Override
    public List<PeriodOfService> findByEmployments(Collection<EmploymentId> employmentIds) {
        if (employmentIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select e from PeriodOfServiceEntity e join fetch e.person where e.realmId = :realmId and %s
                        order by e.validFrom, e.id""", ManyIds.isOneOf("e.employmentId", "ids")).toQueryString(),
                        PeriodOfServiceEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOf(employmentIds))
                .getResultList().stream()
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    // The realm is checked on the person, whose key has the user too.
    @Override
    public List<PeriodOfService> findByUser(UserId userId) {
        return em.createQuery("""
                        select e from PeriodOfServiceEntity e join e.person p where p.realmId = :realmId
                        and p.userId = :userId order by e.validFrom, e.id""", PeriodOfServiceEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("userId", userId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, e -> e.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    // The person comes in the same query, because each period of service reads the user of its person.
    @Override
    public List<PeriodOfService> findByEmployer(OrgUnitId employerId) {
        return em.createQuery("""
                        select e from PeriodOfServiceEntity e join fetch e.person where e.employerId = :employerId
                        order by e.validFrom, e.id""", PeriodOfServiceEntity.class)
                .setParameter("employerId", employerId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, e -> e.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    @Override
    public List<PeriodOfService> findByPerson(PersonId personId) {
        return em.createQuery("""
                        select e from PeriodOfServiceEntity e where e.personId = :personId
                        order by e.validFrom, e.id""", PeriodOfServiceEntity.class)
                .setParameter("personId", personId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, e -> e.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    // The person comes in the same query, because each period of service reads the user of its person.
    @Override
    public List<PeriodOfService> findByPeople(Collection<PersonId> personIds) {
        if (personIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select e from PeriodOfServiceEntity e join fetch e.person where %s
                        order by e.validFrom, e.id""", ManyIds.isOneOf("e.personId", "ids")).toQueryString(),
                        PeriodOfServiceEntity.class)
                .setParameter("ids", ManyIds.textsOf(personIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, e -> e.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    // The person comes in the same query, because each period of service reads the user of its person. The realm is
    // checked on the person, whose key has the user too.
    @Override
    public List<PeriodOfService> findByUsers(Collection<UserId> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select e from PeriodOfServiceEntity e join fetch e.person p where p.realmId = :realmId
                        and %s order by e.validFrom, e.id""",
                                ManyIds.isOneOf("p.userId", "ids")).toQueryString(),
                        PeriodOfServiceEntity.class)
                .setParameter("realmId", realmId.value())
                .setParameter("ids", ManyIds.textsOfKeycloakIds(userIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, e -> e.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    // The person comes in the same query, because each period of service reads the user of its person.
    @Override
    public List<PeriodOfService> findAll(Collection<PeriodOfServiceId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select e from PeriodOfServiceEntity e join fetch e.person where %s""",
                                ManyIds.isOneOf("e.id", "ids")).toQueryString(), PeriodOfServiceEntity.class)
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, e -> e.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    // The IDs come from rows of the realm, so the query finds them by their IDs alone, as findAll does.
    @Override
    public Map<PeriodOfServiceId, UserId> usersOfPeriodsOfService(Collection<PeriodOfServiceId> ids) {
        Map<PeriodOfServiceId, UserId> result = new HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        em.createQuery(QueryText.ofTemplate("""
                        select e.id, e.realmId, p.userId from PeriodOfServiceEntity e join e.person p
                        where p.userId is not null and %s""", ManyIds.isOneOf("e.id", "ids")).toQueryString(),
                        Object[].class)
                .setParameter("ids", ManyIds.textsOf(ids))
                .getResultList().stream()
                .filter(row -> realmId.value().equals(row[1]))
                .forEach(row -> result.put(new PeriodOfServiceId((String) row[0]), new UserId((String) row[2])));
        return result;
    }

    // A read by an employer takes the realm from the employer, for the reason in Rows.ofUnit. A period of service has
    // one employer, so a search by both finds none. A search by a staff number finds its periods of service by it. A
    // search by the end of the contract does not page through the IDs. PostgreSQL then read the periods of service or
    // the terms of every realm in the order of the period of service.
    private static QueryText searchText(PeriodOfServiceStore.PeriodOfServiceFilter search, String afterId,
            boolean count) {
        QueryText found = QueryText.ofConstant(count ? "select count(e) from PeriodOfServiceEntity e where "
                        : search.byContractEnd()
                                ? "select e, p.userId from PeriodOfServiceEntity e join e.person p where "
                                : "select e.id as id from PeriodOfServiceEntity e where ")
                .followedBy(ofEmployerOrRealm(search, !count && search.staffNumber() == null
                        && !search.byContractEnd()))
                .followedBy(search.employerId() != null && search.externalEmployerId() != null
                        ? " and e.externalEmployerId = :externalEmployerId" : "")
                .followedBy(search.staffNumber() == null ? ""
                        : " and e.employmentId in (select m.id from EmploymentEntity m where m.realmId = :realmId"
                                + " and m.staffNumber = :staffNumber)")
                .followedBy(search.date() == null ? ""
                        : " and e.validFrom <= :date and (e.validTo is null or e.validTo > :date)")
                .followedBy(search.byContractEnd() ? endingContract(search) : QueryText.EMPTY)
                .followedBy(afterId == null ? "" : " and e.id > :afterId");
        if (count) {
            return found;
        }
        QueryText ordered = found.followedBy(" order by e.id");
        return search.byContractEnd() ? ordered.followedBy(" offset :first rows fetch first :max rows only")
                : Rows.pageOfIds("r, p.userId", "PeriodOfServiceEntity", "join r.person p", ordered);
    }

    private static QueryText ofEmployerOrRealm(PeriodOfServiceStore.PeriodOfServiceFilter search,
            boolean wholeRealm) {
        if (search.employerId() != null) {
            return QueryText.ofConstant("e.employerId = :employerId and ")
                    .followedBy(Rows.ofUnit("e.realmId", "employerId"));
        }
        if (search.externalEmployerId() != null) {
            return QueryText.ofConstant("e.externalEmployerId = :externalEmployerId and ")
                    .followedBy(Rows.ofRecord("e.realmId", "RefItemEntity", "id", "externalEmployerId"));
        }
        return wholeRealm ? Rows.ofPage("e.realmId") : QueryText.ofConstant("e.realmId = :realmId");
    }

    private static QueryText endingContract(PeriodOfServiceStore.PeriodOfServiceFilter search) {
        return QueryText.ofConstant(
                        " and exists (select t.id from PeriodOfServiceTermsEntity t where t.periodOfServiceId = e.id"
                                + " and t.validFrom <= :termsDate and (t.validTo is null or t.validTo > :termsDate)")
                .followedBy(search.contractEndFrom() == null ? "" : " and t.contractEndDate >= :contractEndFrom")
                .followedBy(search.contractEndTo() == null ? "" : " and t.contractEndDate < :contractEndTo")
                .followedBy(")");
    }

    private <T> TypedQuery<T> searchQuery(PeriodOfServiceStore.PeriodOfServiceFilter search, String afterId,
            boolean count, Class<T> type) {
        TypedQuery<T> query = em.createQuery(searchText(search, afterId, count).toQueryString(), type)
                .setParameter("realmId", realmId.value());
        if (search.staffNumber() != null) {
            query.setParameter("staffNumber", search.staffNumber().value());
        }
        if (search.employerId() != null) {
            query.setParameter("employerId", search.employerId().value());
        }
        if (search.externalEmployerId() != null) {
            query.setParameter("externalEmployerId", search.externalEmployerId().value());
        }
        if (search.date() != null) {
            query.setParameter("date", search.date());
        }
        if (search.byContractEnd()) {
            query.setParameter("termsDate", search.termsDate());
        }
        if (search.contractEndFrom() != null) {
            query.setParameter("contractEndFrom", search.contractEndFrom());
        }
        if (search.contractEndTo() != null) {
            query.setParameter("contractEndTo", search.contractEndTo());
        }
        if (afterId != null) {
            query.setParameter("afterId", afterId);
        }
        return query;
    }

    // Only the user of the person comes with each row. Loading the persons was slower, as #885 measured.
    @Override
    public List<PeriodOfService> searchPage(PeriodOfServiceStore.PeriodOfServiceFilter search, String afterId,
            int first, int max) {
        return Rows.bindPage(searchQuery(search, afterId, false, Object[].class), first, max)
                .getResultList().stream()
                .map(row -> toDomain((PeriodOfServiceEntity) row[0], StoredIds.userId((String) row[1])))
                .toList();
    }

    @Override
    public long countMatching(PeriodOfServiceStore.PeriodOfServiceFilter search) {
        return searchQuery(search, null, true, Long.class).getSingleResult();
    }

    @Override
    public List<PeriodOfServiceTerms> termsOf(Collection<PeriodOfServiceId> periodOfServiceIds) {
        if (periodOfServiceIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select t from PeriodOfServiceTermsEntity t where %s
                        order by t.periodOfServiceId,
                        t.validFrom""", ManyIds.isOneOf("t.periodOfServiceId", "ids")).toQueryString(),
                        PeriodOfServiceTermsEntity.class)
                .setParameter("ids", ManyIds.textsOf(periodOfServiceIds))
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, t -> t.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    @Override
    public List<PeriodOfServiceTerms> termsOn(Collection<PeriodOfServiceId> periodOfServiceIds, LocalDate date) {
        if (periodOfServiceIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(QueryText.ofTemplate("""
                        select t from PeriodOfServiceTermsEntity t where %s
                        and t.validFrom <= :date and (t.validTo is null or t.validTo > :date)""",
                                ManyIds.isOneOf("t.periodOfServiceId", "periodOfServiceIds")).toQueryString(),
                        PeriodOfServiceTermsEntity.class)
                .setParameter("periodOfServiceIds", ManyIds.textsOf(periodOfServiceIds))
                .setParameter("date", date)
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, t -> t.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    @Override
    public void insertAll(List<PeriodOfService> periodsOfService) {
        for (PeriodOfService periodOfService : periodsOfService) {
            // sloplint-allow(complexity/mutable-span): each line sets another column of the new row
            PeriodOfServiceEntity entity = new PeriodOfServiceEntity();
            entity.id = periodOfService.id().value();
            entity.realmId = realmId.value();
            entity.employmentId = periodOfService.employmentId().value();
            entity.personId = periodOfService.personId().value();
            entity.employerId = ExtensionId.textOf(periodOfService.employer().legalEntityId());
            entity.externalEmployerId = ExtensionId.textOf(periodOfService.employer().externalEmployerId());
            entity.continuesPeriodOfServiceId = ExtensionId.textOf(periodOfService.continuesPeriodOfServiceId());
            // The same session reads the row back, and it then needs the person.
            entity.person = em.getReference(PersonEntity.class, periodOfService.personId().value());
            entity.validFrom = periodOfService.period().from();
            entity.validTo = periodOfService.period().to();
            // The column is the one of the employment. The same session reads the row back with it.
            entity.staffNumber = StaffNumber.textOf(periodOfService.staffNumber());
            entity.endReasonId = ExtensionId.textOf(periodOfService.endReasonId());
            entity.source = SourceSystem.textOf(periodOfService.source());
            entity.version = periodOfService.version();
            entity.counted = true;
            em.persist(entity);
        }
        // Other rows refer to these. Hibernate groups inserts by entity type, so these rows go to the
        // database now, before a row that needs them.
        em.flush();
    }

    @Override
    public void updateExisting(PeriodOfService periodOfService) {
        PeriodOfServiceEntity entity = Rows.requireInRealm(em, PeriodOfServiceEntity.class,
                periodOfService.id().value(), realmId, found -> found.realmId);
        entity.validFrom = periodOfService.period().from();
        entity.validTo = periodOfService.period().to();
        entity.endReasonId = ExtensionId.textOf(periodOfService.endReasonId());
        entity.countUp();
    }

    @Override
    public void deleteById(PeriodOfServiceId id) {
        PeriodOfServiceEntity entity = Rows.requireInRealm(em, PeriodOfServiceEntity.class, id.value(), realmId,
                found -> found.realmId);
        ExternalIds.deleteOf(em, realmId, "PERIOD_OF_SERVICE", id.value());
        em.remove(entity);
        em.flush();
        deleteUnused(em, realmId, entity.employmentId);
    }

    /**
     * Removes an employment that holds no period of service any more.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     * @param employmentId the ID of the employment
     */
    static void deleteUnused(EntityManager em, RealmId realmId, String employmentId) {
        em.createQuery("""
                        delete from EmploymentEntity m where m.id = :id and m.realmId = :realmId
                        and not exists (select e.id from PeriodOfServiceEntity e where e.employmentId = m.id)""")
                .setParameter("id", employmentId)
                .setParameter("realmId", realmId.value())
                .executeUpdate();
    }

    @Override
    public void deleteAllTerms(Collection<PeriodOfServiceTermsId> termsIds) {
        List<String> periodOfServiceIds = new ArrayList<>();
        for (PeriodOfServiceTermsId termsId : termsIds) {
            PeriodOfServiceTermsEntity entity = Rows.requireInRealm(em, PeriodOfServiceTermsEntity.class,
                    termsId.value(), realmId, found -> found.realmId);
            em.remove(entity);
            periodOfServiceIds.add(entity.periodOfServiceId);
        }
        em.flush();
        periodOfServiceIds.forEach(id -> Versions.countUpPeriodOfService(em, realmId, id));
    }

    @Override
    public List<PeriodOfServiceTerms> termsOf(PeriodOfServiceId periodOfServiceId) {
        return em.createQuery("""
                        select t from PeriodOfServiceTermsEntity t where t.periodOfServiceId = :periodOfServiceId
                        order by t.validFrom""", PeriodOfServiceTermsEntity.class)
                .setParameter("periodOfServiceId", periodOfServiceId.value())
                .getResultList().stream()
                .filter(Rows.inRealm(realmId, t -> t.realmId))
                .map(JpaPeriodOfServiceStore::toDomain)
                .toList();
    }

    @Override
    public void insertTerms(PeriodOfServiceTerms terms) {
        PeriodOfServiceTermsEntity entity = new PeriodOfServiceTermsEntity();
        entity.id = terms.id().value();
        entity.realmId = realmId.value();
        entity.periodOfServiceId = terms.periodOfServiceId().value();
        copyToEntity(terms, entity);
        em.persist(entity);
        Versions.countUpPeriodOfService(em, realmId, terms.periodOfServiceId().value());
    }

    @Override
    public void updateAllTerms(List<PeriodOfServiceTerms> terms) {
        List<String> periodOfServiceIds = new ArrayList<>();
        for (PeriodOfServiceTerms changed : terms) {
            PeriodOfServiceTermsEntity entity = Rows.requireInRealm(em, PeriodOfServiceTermsEntity.class,
                    changed.id().value(), realmId, found -> found.realmId);
            copyToEntity(changed, entity);
            periodOfServiceIds.add(entity.periodOfServiceId);
        }
        // A split shortens this row and then inserts the next one. The database must see the shorter row first.
        em.flush();
        periodOfServiceIds.forEach(id -> Versions.countUpPeriodOfService(em, realmId, id));
    }

    private static void copyToEntity(PeriodOfServiceTerms terms, PeriodOfServiceTermsEntity entity) {
        entity.validFrom = terms.period().from();
        entity.validTo = terms.period().to();
        entity.employmentTypeId = ExtensionId.textOf(terms.employmentTypeId());
        entity.gradeId = ExtensionId.textOf(terms.gradeId());
        entity.status = terms.status().name();
        entity.leaveReasonId = ExtensionId.textOf(terms.leaveReasonId());
        entity.workPercent = terms.workPercent();
        entity.contractEndDate = terms.contractEndDate();
        entity.attributes = terms.attributes();
    }

    static PeriodOfService toDomain(PeriodOfServiceEntity e) {
        return toDomain(e, StoredIds.userId(e.person.userId));
    }

    static PeriodOfService toDomain(PeriodOfServiceEntity e, UserId userId) {
        return new PeriodOfService(new PeriodOfServiceId(e.id), new EmploymentId(e.employmentId),
                new PersonId(e.personId), userId,
                new Employer(StoredIds.orgUnitId(e.employerId), StoredIds.refItemId(e.externalEmployerId)),
                new ValidPeriod(e.validFrom, e.validTo), StaffNumber.ofStored(e.staffNumber),
                StoredIds.refItemId(e.endReasonId),
                SourceSystem.ofStored(e.source),
                StoredIds.periodOfServiceId(e.continuesPeriodOfServiceId), e.version);
    }

    static Employment toDomain(EmploymentEntity m) {
        return new Employment(new EmploymentId(m.id), new PersonId(m.personId),
                new Employer(StoredIds.orgUnitId(m.employerId), StoredIds.refItemId(m.externalEmployerId)),
                StaffNumber.ofStored(m.staffNumber));
    }

    static PeriodOfServiceTerms toDomain(PeriodOfServiceTermsEntity e) {
        return new PeriodOfServiceTerms(new PeriodOfServiceTermsId(e.id), new PeriodOfServiceId(e.periodOfServiceId),
                new ValidPeriod(e.validFrom, e.validTo), StoredIds.refItemId(e.employmentTypeId),
                StoredIds.refItemId(e.gradeId), EmploymentStatus.valueOf(e.status),
                StoredIds.refItemId(e.leaveReasonId), e.workPercent, e.contractEndDate, e.attributes);
    }
}
