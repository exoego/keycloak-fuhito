package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import net.exoego.keycloak.fuhito.domain.EffectiveChange;
import net.exoego.keycloak.fuhito.domain.EffectiveChange.DatedResource;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.store.EffectiveChangeStore;

/**
 * Reads what takes effect on which date from the valid periods in the database of Keycloak.
 */
public class JpaEffectiveChangeStore implements EffectiveChangeStore {

    // Only this read compares REALM_ID || '' with a start, so only it takes the indexes of the starts in the change set
    // 0.1.0-effective-change-indexes.
    private static final String REALM_OF_START = "(x.realmId || '')";

    private record Source(String entity, String idField, DatedResource kind, String realmOfStart) {

        Source(String entity, String idField, DatedResource kind) {
            this(entity, idField, kind, "x.realmId");
        }

        // A change on a date ends one row and starts the next. The union keeps one entry for both.
        Stream<String> dateSelects() {
            return Stream.of(selectByDate("validFrom", realmOfStart), selectByDate("validTo", "x.realmId"));
        }

        private String selectByDate(String dateField, String realm) {
            return """
                    select x.%1$s as date, '%2$s' as kind, x.%3$s as resourceId from %4$s x
                    where %5$s = :realmId and x.%1$s >= :from and x.%1$s < :to
                    """.formatted(dateField, kind.name(), idField, entity, realm);
        }
    }

    private static final String CHANGES = Stream.of(
                    new Source("OrgUnitVersionEntity", "orgUnitId", DatedResource.ORG_UNIT),
                    new Source("OrgUnitLinkEntity", "childId", DatedResource.ORG_UNIT, REALM_OF_START),
                    new Source("PeriodOfServiceEntity", "id", DatedResource.PERIOD_OF_SERVICE),
                    new Source("EmploymentTermsEntity", "periodOfServiceId", DatedResource.PERIOD_OF_SERVICE),
                    new Source("AssignmentEntity", "assignmentId", DatedResource.ASSIGNMENT),
                    new Source("ReportingLineEntity", "id", DatedResource.REPORTING_LINE),
                    new Source("QualificationEntity", "id", DatedResource.QUALIFICATION),
                    new Source("UnitRoleEntity", "id", DatedResource.UNIT_ROLE, REALM_OF_START))
            .flatMap(Source::dateSelects)
            .collect(Collectors.joining("union\n"));

    private static final String QUERY = CHANGES + "order by date, kind, resourceId";

    // The count needs the rows of the union, so the union goes into a with clause.
    private static final String COUNT = "with Changes as (\n" + CHANGES + ")\nselect count(*) from Changes c";

    private final EntityManager em;
    private final RealmId realmId;

    /**
     * Creates the store.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaEffectiveChangeStore(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public List<EffectiveChange> listPage(LocalDate from, LocalDate to, int first, int max) {
        return ReadLimit.readHiddenToo(em, () -> inRange(QUERY, from, to, Object[].class)
                .setFirstResult(first)
                .setMaxResults(max)
                .getResultList()).stream()
                .map(row -> new EffectiveChange((LocalDate) row[0], DatedResource.valueOf((String) row[1]),
                        (String) row[2]))
                .toList();
    }

    @Override
    public long countMatching(LocalDate from, LocalDate to) {
        return ReadLimit.readHiddenToo(em, () -> inRange(COUNT, from, to, Long.class).getSingleResult());
    }

    private <T> TypedQuery<T> inRange(String text, LocalDate from, LocalDate to, Class<T> type) {
        return em.createQuery(text, type)
                .setParameter("realmId", realmId.value())
                .setParameter("from", from)
                .setParameter("to", to);
    }
}
