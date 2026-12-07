package net.exoego.keycloak.fuhito.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The hash of an ID that a mask or an erase removed. Nothing in the row tells whose ID it was.
 */
@Entity
@Table(name = "FUHITO_REMOVED_ID")
public class RemovedIdEntity {

    @Id
    @Column(name = "ID", length = 36)
    String id;

    @Column(name = "REALM_ID", nullable = false, length = 36)
    String realmId;

    @Column(name = "HASH", nullable = false, length = 64)
    String hash;

    /**
     * Creates an empty entity for JPA.
     */
    public RemovedIdEntity() {
    }
}
