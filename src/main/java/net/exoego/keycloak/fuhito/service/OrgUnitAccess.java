package net.exoego.keycloak.fuhito.service;

import net.exoego.keycloak.fuhito.domain.FuhitoException;
import net.exoego.keycloak.fuhito.domain.OrgUnitId;
import net.exoego.keycloak.fuhito.domain.ResourceId;
import net.exoego.keycloak.fuhito.domain.ValidPeriod;

/**
 * Tells whether the caller of a write may write for an org unit. Every write asks before it changes something. A write
 * that changes nothing does not ask. Each method fails with {@link FuhitoException.Reason#FORBIDDEN} and
 * {@code org_unit.not_allowed}.
 */
public interface OrgUnitAccess {

    /**
     * Lets every write pass. It is for a write that no client asks for.
     */
    OrgUnitAccess ANY = new OrgUnitAccess() {
        @Override
        public void requireUnit(OrgUnitId orgUnitId, ValidPeriod period) {
        }

        @Override
        public void requireResource(ResourceId<?> resourceId) {
        }

        @Override
        public void requireAnyUnit() {
        }

        @Override
        public void requireWholeRealm() {
        }

        @Override
        public OrgUnitAccess rememberingReads() {
            return this;
        }
    };

    /**
     * Requires that the caller may write for an org unit on every date of a period from today on. For a period that
     * ends by today, the caller must be allowed today.
     *
     * @param orgUnitId the ID of the org unit
     * @param period the dates that the write is about
     */
    void requireUnit(OrgUnitId orgUnitId, ValidPeriod period);

    /**
     * Requires that the caller may write a stored resource. A resource that does not exist passes, because the write
     * fails on its own.
     *
     * @param resourceId the ID of the resource
     */
    void requireResource(ResourceId<?> resourceId);

    /**
     * Requires that the caller may write for at least one org unit. It is for a new person, who has no assignment yet.
     */
    void requireAnyUnit();

    /**
     * Requires that the caller may write for the whole realm.
     */
    void requireWholeRealm();

    /**
     * Returns the same checks that read the place of each org unit once. They suit a list of writes that moves no org
     * unit.
     *
     * @return the checks
     */
    OrgUnitAccess rememberingReads();
}
