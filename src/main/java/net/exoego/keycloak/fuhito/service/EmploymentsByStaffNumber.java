package net.exoego.keycloak.fuhito.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.Employment;
import net.exoego.keycloak.fuhito.domain.EmploymentId;
import net.exoego.keycloak.fuhito.domain.ExtensionId;
import net.exoego.keycloak.fuhito.domain.PersonId;
import net.exoego.keycloak.fuhito.domain.StaffNumber;
import net.exoego.keycloak.fuhito.store.PeriodOfServiceStore;

import static net.exoego.keycloak.fuhito.service.EmploymentRules.requireOwnStaffNumber;

/**
 * The employments that new periods of service join, found by the staff number. A period of service with the
 * number of an employment of its person at its employer joins that employment. A period of service with no number
 * gets a new employment.
 */
final class EmploymentsByStaffNumber {

    private final PeriodOfServiceStore store;
    // Each employer gives its own numbers, so two of them may give the same number to two people.
    private final Map<StaffNumber, List<Employment>> byNumber = new HashMap<>();
    private final Map<EmploymentId, Employment> made = new LinkedHashMap<>();

    EmploymentsByStaffNumber(PeriodOfServiceStore store) {
        this.store = store;
    }

    void readAhead(Collection<StaffNumber> staffNumbers) {
        List<StaffNumber> unread = staffNumbers.stream().filter(Objects::nonNull).distinct()
                .filter(number -> !byNumber.containsKey(number)).toList();
        unread.forEach(number -> byNumber.put(number, new ArrayList<>()));
        store.employmentsWithStaffNumbers(unread).forEach(e -> byNumber.get(e.staffNumber()).add(e));
    }

    // Fails when another person has the number at the employer.
    Employment employmentOf(PersonId personId, Employer employer, StaffNumber staffNumber) {
        if (staffNumber == null) {
            return new Employment(ExtensionId.randomId(EmploymentId::new), personId, employer, null);
        }
        readAhead(List.of(staffNumber));
        List<Employment> holders = byNumber.get(staffNumber);
        Optional<Employment> found = holders.stream().filter(e -> employer.equals(e.employer())).findFirst();
        requireOwnStaffNumber(staffNumber, personId, found.map(Employment::personId).stream().toList());
        return found.orElseGet(() -> new Employment(ExtensionId.randomId(EmploymentId::new), personId, employer,
                staffNumber));
    }

    // A new employment is stored once a period of service that passed its checks joins it.
    void keepNew(Employment employment) {
        boolean known = employment.staffNumber() != null && byNumber.get(employment.staffNumber()).stream()
                .anyMatch(e -> e.id().equals(employment.id()));
        if (!known && made.putIfAbsent(employment.id(), employment) == null && employment.staffNumber() != null) {
            byNumber.get(employment.staffNumber()).add(employment);
        }
    }

    void insertNew() {
        store.insertEmployments(List.copyOf(made.values()));
        made.clear();
    }
}
