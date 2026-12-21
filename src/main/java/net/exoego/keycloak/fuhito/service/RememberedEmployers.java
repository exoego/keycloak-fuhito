package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import net.exoego.keycloak.fuhito.domain.Employer;
import net.exoego.keycloak.fuhito.domain.ExternalEmployerCode;
import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;

/**
 * Asks other rules once for each question, and gives the same answer or the same error again. A list of an import
 * changes no org unit and no reference item, so the answers hold for all of its rows.
 */
final class RememberedEmployers implements Employers {

    private record Question(OrgUnitId employerId, ExternalEmployerCode externalEmployer, LocalDate from) {
    }

    private record Cover(Employer employer, ValidPeriod period) {
    }

    private record Answer(Employer employer, FuhitoException error) {

        static Answer ofQuestion(Supplier<Employer> ask) {
            try {
                return new Answer(ask.get(), null);
            } catch (FuhitoException e) {
                return new Answer(null, e);
            }
        }

        Employer getOrThrow() {
            if (error != null) {
                throw error;
            }
            return employer;
        }
    }

    private final Employers employers;
    private final Map<Question, Answer> employerOf = new HashMap<>();
    private final Map<Cover, Answer> covers = new HashMap<>();

    RememberedEmployers(Employers employers) {
        this.employers = employers;
    }

    @Override
    public Employer employerOf(OrgUnitId requestedId, ExternalEmployerCode externalEmployer, LocalDate firstDate) {
        return employerOf.computeIfAbsent(new Question(requestedId, externalEmployer, firstDate),
                question -> Answer.ofQuestion(() -> employers.employerOf(requestedId, externalEmployer, firstDate)))
                        .getOrThrow();
    }

    @Override
    public void requireCovers(Employer employer, ValidPeriod period) {
        covers.computeIfAbsent(new Cover(employer, period), cover -> Answer.ofQuestion(() -> {
            employers.requireCovers(employer, period);
            return employer;
        })).getOrThrow();
    }
}
