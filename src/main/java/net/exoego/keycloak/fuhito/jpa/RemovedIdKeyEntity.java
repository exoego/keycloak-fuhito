package net.exoego.keycloak.fuhito.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The key of one realm for the hashes of the IDs that a mask or an erase removed. No API gives it.
 */
@Entity
@Table(name = "FUHITO_REMOVED_ID_KEY")
public class RemovedIdKeyEntity {

    @Id
    @Column(name = "REALM_ID", length = 36)
    String realmId;

    @Column(name = "SECRET", nullable = false, length = 44)
    String secret;

    /**
     * Creates an empty entity for JPA.
     */
    public RemovedIdKeyEntity() {
    }
}
