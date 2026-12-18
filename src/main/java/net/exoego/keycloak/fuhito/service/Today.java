package net.exoego.keycloak.fuhito.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import net.exoego.keycloak.fuhito.domain.OrgUnitId;

/**
 * What today is. The realm decides it, and an org unit can decide it for itself and the units below it.
 */
public interface Today {

    /**
     * Returns the date of the realm.
     *
     * @return today for the realm
     */
    LocalDate ofRealm();

    /**
     * Returns the date of an org unit. It follows the nearest setting at the unit or above it, or the realm.
     *
     * @param orgUnitId the ID of the org unit
     * @return today for the org unit
     */
    LocalDate ofUnit(OrgUnitId orgUnitId);

    /**
     * Returns the date of each of some org units, as {@link #ofUnit} does.
     *
     * @param orgUnitIds the IDs of the org units
     * @return today by the ID of the org unit
     */
    default Map<OrgUnitId, LocalDate> ofUnits(Collection<OrgUnitId> orgUnitIds) {
        Map<OrgUnitId, LocalDate> dates = new HashMap<>();
        orgUnitIds.forEach(id -> dates.put(id, ofUnit(id)));
        return dates;
    }

    /**
     * Returns every date that is today somewhere in the realm.
     *
     * @return the date of the realm and the dates of the org units with their own settings
     */
    Set<LocalDate> datesEverywhere();

    /**
     * Makes a rule where every org unit is on the date of one clock.
     *
     * @param clock the clock whose date is the date of the realm
     * @return the rule
     */
    static Today ofClock(Clock clock) {
        return new OneClock(clock);
    }

    /**
     * A rule where every org unit is on the date of one clock.
     *
     * @param clock the clock whose date is the date of the realm
     */
    record OneClock(Clock clock) implements Today {

        @Override
        public LocalDate ofRealm() {
            return LocalDate.now(clock);
        }

        @Override
        public LocalDate ofUnit(OrgUnitId orgUnitId) {
            return ofRealm();
        }

        @Override
        public Set<LocalDate> datesEverywhere() {
            return Set.of(ofRealm());
        }
    }
}
