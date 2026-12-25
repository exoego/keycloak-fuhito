package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import com.google.errorprone.annotations.CompileTimeConstant;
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

    // Only this read compares REALM_ID || '' with a start, so only it takes IDX_FUHITO_ORG_UNIT_LINK_FROM and
    // IDX_FUHITO_UNIT_ROLE_FROM.
    private static final QueryText REALM_OF_START = QueryText.ofConstant("(x.realmId || '')");

    private static final QueryText REALM = QueryText.ofConstant("x.realmId");

    private record Source(QueryText entity, QueryText idField, DatedResource kind, QueryText realmOfStart) {

        static Source ofEntity(@CompileTimeConstant final String entity, @CompileTimeConstant final String idField,
                DatedResource kind) {
            return new Source(QueryText.ofConstant(entity), QueryText.ofConstant(idField), kind, REALM);
        }

        Source withIndexedStart() {
            return new Source(entity, idField, kind, REALM_OF_START);
        }

        // A change on a date ends one row and starts the next. The union keeps one entry for both.
        Stream<QueryText> dateSelects() {
            return Stream.of(selectByDate("validFrom", realmOfStart), selectByDate("validTo", REALM));
        }

        private QueryText selectByDate(@CompileTimeConstant final String dateField, QueryText realm) {
            return QueryText.ofTemplate("""
                    select x.%1$s as date, '%2$s' as kind, x.%3$s as resourceId from %4$s x
                    where %5$s = :realmId and x.%1$s >= :from and x.%1$s < :to
                    """, QueryText.ofConstant(dateField), QueryText.enumName(kind), idField, entity, realm);
        }
    }

    private static final QueryText CHANGES = QueryText.joinedBy("union\n", Stream.of(
                    Source.ofEntity("OrgUnitVersionEntity", "orgUnitId", DatedResource.ORG_UNIT),
                    Source.ofEntity("OrgUnitLinkEntity", "childId", DatedResource.ORG_UNIT).withIndexedStart(),
                    Source.ofEntity("PeriodOfServiceEntity", "id", DatedResource.PERIOD_OF_SERVICE),
                    Source.ofEntity("PeriodOfServiceTermsEntity", "periodOfServiceId", DatedResource.PERIOD_OF_SERVICE),
                    Source.ofEntity("AssignmentEntity", "assignmentId", DatedResource.ASSIGNMENT),
                    Source.ofEntity("ReportingLineEntity", "id", DatedResource.REPORTING_LINE),
                    Source.ofEntity("QualificationEntity", "id", DatedResource.QUALIFICATION),
                    Source.ofEntity("UnitRoleEntity", "id", DatedResource.UNIT_ROLE).withIndexedStart(),
                    Source.ofEntity("RefItemNameEntity", "refItemId", DatedResource.REF_ITEM),
                    Source.ofEntity("PersonNameEntity", "personId", DatedResource.PERSON))
            .flatMap(Source::dateSelects)
            .toList());

    private static final QueryText QUERY = CHANGES.followedBy("order by date, kind, resourceId");

    // The count needs the rows of the union, so the union goes into a with clause.
    private static final QueryText COUNT = QueryText.ofConstant("with Changes as (\n").followedBy(CHANGES)
            .followedBy(")\nselect count(*) from Changes c");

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

    private <T> TypedQuery<T> inRange(QueryText text, LocalDate from, LocalDate to, Class<T> type) {
        return em.createQuery(text.toQueryString(), type)
                .setParameter("realmId", realmId.value())
                .setParameter("from", from)
                .setParameter("to", to);
    }
}
