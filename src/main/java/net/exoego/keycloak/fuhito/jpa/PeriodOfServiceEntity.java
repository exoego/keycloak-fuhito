package net.exoego.keycloak.fuhito.jpa;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.hibernate.annotations.Filter;
import org.hibernate.annotations.Formula;

/**
 * The relationship between a person and an employer, for a period. The employer is a legal entity of the realm in
 * {@code employerId}, or an external employer in {@code externalEmployerId}.
 */
@Entity
@Table(name = "FUHITO_PERIOD_OF_SERVICE")
@Filter(name = ReadLimit.PEOPLE, condition = ReadLimit.PERIOD_OF_SERVICE, deduceAliasInjectionPoints = false)
public class PeriodOfServiceEntity implements VersionedRow {

    @Id
    @Column(name = "ID", length = 36)
    String id;

    @Column(name = "REALM_ID", nullable = false, length = 36)
    String realmId;

    @Column(name = "EMPLOYMENT_ID", nullable = false, length = 36, updatable = false)
    String employmentId;

    // The person and the employer are the ones of the employment. They never change, so the reads by them need no
    // join.
    @Column(name = "PERSON_ID", nullable = false, length = 36)
    String personId;

    @Column(name = "EMPLOYER_ID", length = 36, updatable = false)
    String employerId;

    @Column(name = "EXTERNAL_EMPLOYER_ID", length = 36, updatable = false)
    String externalEmployerId;

    // Only for reads. The column is written through personId.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "PERSON_ID", insertable = false, updatable = false)
    PersonEntity person;

    @Column(name = "VALID_FROM", nullable = false)
    LocalDate validFrom;

    @Column(name = "VALID_TO")
    LocalDate validTo;

    @Formula("(SELECT m.STAFF_NUMBER FROM FUHITO_EMPLOYMENT m WHERE m.ID = {alias}.EMPLOYMENT_ID)")
    String staffNumber;

    @Column(name = "END_REASON_ID", length = 36)
    String endReasonId;

    @Column(name = "CONTINUES_PERIOD_OF_SERVICE_ID", length = 36, updatable = false)
    String continuesPeriodOfServiceId;

    @Column(name = "SOURCE", length = 64)
    String source;

    @Column(name = "VERSION", nullable = false)
    long version;

    // True once a write of this session counted up the version. A session of Keycloak has one transaction.
    @Transient
    boolean counted;

    /**
     * Creates an empty entity for JPA.
     */
    public PeriodOfServiceEntity() {
    }

    @Override
    public boolean isCounted() {
        return counted;
    }

    @PostLoad
    void restoreCountedMark() {
        counted |= JpaLongWrite.isMarkedCounted(PeriodOfServiceEntity.class, id);
    }

    // A write may change several rows of the resource. It counts up the version once.
    void countUp() {
        if (!counted) {
            version = Versions.nextAfter(version);
            counted = true;
        }
    }
}
