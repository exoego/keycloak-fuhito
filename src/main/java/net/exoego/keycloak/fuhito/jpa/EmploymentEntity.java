package net.exoego.keycloak.fuhito.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;

/**
 * A person at an employer, with the staff number that the employer gives. It holds the periods of service of the
 * person there. The employer is a legal entity of the realm in {@code employerId}, or an external employer in
 * {@code externalEmployerId}.
 */
@Entity
@Table(name = "FUHITO_EMPLOYMENT")
@Filter(name = ReadLimit.RECORDS, condition = ReadLimit.EMPLOYMENT, deduceAliasInjectionPoints = false)
public class EmploymentEntity {

    @Id
    @Column(name = "ID", length = 36)
    String id;

    @Column(name = "REALM_ID", nullable = false, length = 36)
    String realmId;

    @Column(name = "PERSON_ID", nullable = false, length = 36, updatable = false)
    String personId;

    @Column(name = "EMPLOYER_ID", length = 36, updatable = false)
    String employerId;

    @Column(name = "EXTERNAL_EMPLOYER_ID", length = 36, updatable = false)
    String externalEmployerId;

    @Column(name = "STAFF_NUMBER", length = 64)
    String staffNumber;

    /**
     * Creates an empty entity for JPA.
     */
    public EmploymentEntity() {
    }
}
