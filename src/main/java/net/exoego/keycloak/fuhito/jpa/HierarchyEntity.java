package net.exoego.keycloak.fuhito.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/**
 * A named tree of org units in a realm.
 */
@Entity
@Table(name = "FUHITO_HIERARCHY")
public class HierarchyEntity implements VersionedRow {

    @Id
    @Column(name = "ID", length = 36)
    private String id;

    @Column(name = "REALM_ID", nullable = false, length = 36)
    private String realmId;

    @Column(name = "CODE", nullable = false, length = 64)
    private String code;

    @Column(name = "NAME", nullable = false, length = 255)
    private String name;

    @Column(name = "VERSION", nullable = false)
    private long version;

    // True once a write of this session counted up the version. A session of Keycloak has one transaction.
    @Transient
    private boolean counted;

    /**
     * Creates an empty entity for JPA.
     */
    public HierarchyEntity() {
    }

    @Override
    public boolean isCounted() {
        return counted;
    }

    @PostLoad
    void restoreCountedMark() {
        counted |= JpaLongWrite.isMarkedCounted(HierarchyEntity.class, id);
    }

    /**
     * Returns the ID.
     *
     * @return the ID
     */
    public String getId() {
        return id;
    }

    /**
     * Sets the ID.
     *
     * @param id the ID
     */
    public void setId(String id) {
        this.id = id;
    }

    /**
     * Returns the ID of the realm that owns this hierarchy.
     *
     * @return the realm ID
     */
    public String getRealmId() {
        return realmId;
    }

    /**
     * Sets the ID of the realm that owns this hierarchy.
     *
     * @param realmId the realm ID
     */
    public void setRealmId(String realmId) {
        this.realmId = realmId;
    }

    /**
     * Returns the code, which is unique in the realm.
     *
     * @return the code
     */
    public String getCode() {
        return code;
    }

    /**
     * Sets the code, which is unique in the realm.
     *
     * @param code the code
     */
    public void setCode(String code) {
        this.code = code;
    }

    /**
     * Returns the name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the name.
     *
     * @param name the name
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Returns the version, which each write counts up.
     *
     * @return the version
     */
    public long getVersion() {
        return version;
    }

    /**
     * Sets the version of a new row. A later write in the same session keeps it.
     *
     * @param version the version
     */
    public void setVersion(long version) {
        this.version = version;
        counted = true;
    }

    // A write and a change of its IDs of other systems count up the version once.
    void countUp() {
        if (!counted) {
            version = Versions.nextAfter(version);
            counted = true;
        }
    }
}
