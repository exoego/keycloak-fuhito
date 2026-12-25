package net.exoego.keycloak.fuhito.jpa;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.google.errorprone.annotations.CompileTimeConstant;
import jakarta.persistence.EntityManager;
import net.exoego.keycloak.fuhito.domain.ExternalIdRow;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.RealmId;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.service.MaskedPeople;

/**
 * Reads whose data is masked, for one request. The first question about a person or about a kind of record takes
 * one read of that person or record. The second one reads every masked person of the realm, or every record of
 * them of that kind, so a list of writes takes no read for each row.
 */
public class JpaMaskedPeople implements MaskedPeople {

    private static final String MASKED = "select m.personId from PersonMaskEntity m where m.realmId = :realmId";

    // The person of each record of a kind, as a realm and an ID. A reporting line has two.
    private static final Map<ExternalIdRow.ResourceKind, List<QueryText>> OWNERS = Map.of(
            ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, List.of(QueryText.ofConstant("""
                    select e.realmId, e.id, e.personId from PeriodOfServiceEntity e where %s""")),
            ExternalIdRow.ResourceKind.ASSIGNMENT, List.of(QueryText.ofConstant("""
                    select distinct e.realmId, a.assignmentId, e.personId from AssignmentEntity a, PeriodOfServiceEntity
                    e
                    where e.id = a.periodOfServiceId and %s""")),
            ExternalIdRow.ResourceKind.QUALIFICATION, List.of(QueryText.ofConstant("""
                    select q.realmId, q.id, q.personId from QualificationEntity q where %s""")),
            ExternalIdRow.ResourceKind.UNIT_ROLE, List.of(QueryText.ofConstant("""
                    select e.realmId, r.id, e.personId from UnitRoleEntity r, PeriodOfServiceEntity e
                    where e.id = r.periodOfServiceId and %s""")),
            ExternalIdRow.ResourceKind.REPORTING_LINE, List.of(QueryText.ofConstant("""
                    select l.realmId, l.id, l.managerPersonId from ReportingLineEntity l where %s"""),
                    QueryText.ofConstant("""
                    select distinct e.realmId, l.id, e.personId
                    from ReportingLineEntity l, AssignmentEntity a, PeriodOfServiceEntity e
                    where a.assignmentId = l.assignmentId and e.id = a.periodOfServiceId and %s""")));

    // What names the record and what names its person, in the queries above, in their order.
    private static final Map<ExternalIdRow.ResourceKind, List<QueryText[]>> PATHS = Map.of(
            ExternalIdRow.ResourceKind.PERIOD_OF_SERVICE, List.<QueryText[]>of(pathsOf("e.id", "e.personId")),
            ExternalIdRow.ResourceKind.ASSIGNMENT, List.<QueryText[]>of(pathsOf("a.assignmentId", "e.personId")),
            ExternalIdRow.ResourceKind.QUALIFICATION, List.<QueryText[]>of(pathsOf("q.id", "q.personId")),
            ExternalIdRow.ResourceKind.UNIT_ROLE, List.<QueryText[]>of(pathsOf("r.id", "e.personId")),
            ExternalIdRow.ResourceKind.REPORTING_LINE, List.of(pathsOf("l.id", "l.managerPersonId"),
                    pathsOf("l.id", "e.personId")));

    private static QueryText[] pathsOf(@CompileTimeConstant final String ofRecord,
            @CompileTimeConstant final String ofPerson) {
        return new QueryText[] {QueryText.ofConstant(ofRecord), QueryText.ofConstant(ofPerson)};
    }

    private final EntityManager em;
    private final RealmId realmId;
    private final Map<PersonId, Boolean> people = new HashMap<>();
    private Set<PersonId> everyPerson;
    private final Set<ExternalIdRow.ResourceKind> asked = EnumSet.noneOf(ExternalIdRow.ResourceKind.class);
    private final Map<ExternalIdRow.ResourceKind, Map<String, PersonId>> records = new EnumMap<>(
            ExternalIdRow.ResourceKind.class);

    /**
     * Creates the reader.
     *
     * @param em the entity manager of the request
     * @param realmId the ID of the realm
     */
    public JpaMaskedPeople(EntityManager em, RealmId realmId) {
        this.em = em;
        this.realmId = realmId;
    }

    @Override
    public boolean isMasked(PersonId personId) {
        if (everyPerson != null) {
            return everyPerson.contains(personId);
        }
        if (people.isEmpty() || people.containsKey(personId)) {
            return people.computeIfAbsent(personId, id -> !em.createQuery("""
                            select m.id from PersonMaskEntity m where m.realmId = :realmId
                            and m.personId = :personId""", String.class)
                    .setParameter("realmId", realmId.value())
                    .setParameter("personId", id.value())
                    .getResultList().isEmpty());
        }
        everyPerson = new HashSet<>(em.createQuery(QueryText.ofConstant(MASKED).toQueryString(), String.class)
                .setParameter("realmId", realmId.value())
                .getResultList().stream()
                .map(PersonId::new)
                .toList());
        return everyPerson.contains(personId);
    }

    @Override
    public Optional<PersonId> ownerOf(ResourceId<?> resourceId) {
        if (resourceId instanceof PersonId personId) {
            return Optional.of(personId).filter(this::isMasked);
        }
        ExternalIdRow.ResourceKind kind = resourceId.resourceKind();
        if (!OWNERS.containsKey(kind)) {
            return Optional.empty();
        }
        if (asked.add(kind)) {
            return rowsOfRecords(kind, 0, "= :id", "id", resourceId.value()).stream()
                    .map(row -> new PersonId((String) row[2]))
                    .filter(this::isMasked)
                    .findFirst();
        }
        return Optional.ofNullable(records.computeIfAbsent(kind, this::ofMasked).get(resourceId.value()));
    }

    private Map<String, PersonId> ofMasked(ExternalIdRow.ResourceKind kind) {
        Map<String, PersonId> owners = new HashMap<>();
        rowsOfRecords(kind, 1, "in (" + MASKED + ")", "realmId", realmId.value())
                .forEach(row -> owners.put((String) row[1], new PersonId((String) row[2])));
        return owners;
    }

    // The rows of the records that one of the two paths names, by the ID of a record or by the masked people.
    private List<Object[]> rowsOfRecords(ExternalIdRow.ResourceKind kind, int path,
            @CompileTimeConstant final String condition, String parameter, String value) {
        List<QueryText> queries = OWNERS.get(kind);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < queries.size(); i++) {
            QueryText named = PATHS.get(kind).get(i)[path].followedBy(" ").followedBy(condition);
            em.createQuery(queries.get(i).filledWith(named).toQueryString(), Object[].class)
                    .setParameter(parameter, value)
                    .getResultList().stream()
                    .filter(Rows.inRealm(realmId, row -> (String) row[0]))
                    .forEach(rows::add);
        }
        return rows;
    }
}
