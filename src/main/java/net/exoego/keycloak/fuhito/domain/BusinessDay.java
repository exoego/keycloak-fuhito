package net.exoego.keycloak.fuhito.domain;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Map;

/**
 * Decides what "today" is for a realm, and for an org unit that has its own settings.
 * The date comes from a time zone that is set, never from the time zone of the server.
 * A setting can also say at which time of day the date changes, for example 04:00.
 */
public final class BusinessDay {

    // Strict, so that 24:00 is not read as 00:00.
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT);

    private BusinessDay() {
    }

    /**
     * Where a date is decided, and when the date changes there.
     *
     * @param zone the time zone
     * @param dayStart the time of day when the date changes
     */
    public record Rule(ZoneId zone, LocalTime dayStart) {

        /**
         * Builds a clock whose date is the date of this rule.
         * {@code LocalDate.now(clock)} gives the date. The instant of the clock is moved back by the day start,
         * so it must not be used as a time stamp.
         *
         * @param base the clock that gives the real time
         * @return the clock
         */
        public Clock dateClock(Clock base) {
            // Before the day start, the date is still the date of the day before.
            return Clock.offset(base.withZone(zone), Duration.ofSeconds(-dayStart.toSecondOfDay()));
        }

        /**
         * Returns this rule with the settings of an org unit on top. A missing setting keeps the value of this rule.
         *
         * @param timeZone the time zone of the org unit, or null for none
         * @param newDayStart the day start of the org unit as {@code HH:mm}, or null or blank for none
         * @return the rule for the org unit
         * @throws FuhitoException when the day start has a bad form
         */
        public Rule withUnitSettings(ZoneId timeZone, String newDayStart) {
            return new Rule(timeZone == null ? zone : timeZone,
                    nullOrBlank(newDayStart) ? dayStart : parseTime(newDayStart, "org_unit.day_start_invalid"));
        }
    }

    /**
     * Builds the rule of a realm.
     *
     * @param timeZone the time zone of the realm, for example {@code Asia/Tokyo}
     * @param dayStart the time of day when the date changes, as {@code HH:mm}, or null or blank for 00:00
     * @return the rule
     * @throws FuhitoException when the time zone is missing or unknown, or the day start has a bad form
     */
    public static Rule realmRule(String timeZone, String dayStart) {
        if (nullOrBlank(timeZone)) {
            throw FuhitoException.dataConflict("realm.time_zone_missing", Map.of());
        }
        return new Rule(parseZone(timeZone, "realm.time_zone_invalid"),
                nullOrBlank(dayStart) ? LocalTime.MIDNIGHT : parseTime(dayStart, "realm.day_start_invalid"));
    }

    /**
     * Builds a clock whose date is the date of a realm.
     *
     * @param timeZone the time zone of the realm
     * @param dayStart the time of day when the date changes, as {@code HH:mm}, or null or blank for 00:00
     * @param base the clock that gives the real time
     * @return the clock of the realm
     * @throws FuhitoException when the time zone is missing or unknown, or the day start has a bad form
     */
    public static Clock realmDateClock(String timeZone, String dayStart, Clock base) {
        return realmRule(timeZone, dayStart).dateClock(base);
    }

    /**
     * Reads the time zone that a request gives an org unit. It takes only the ID in the form that Java gives back,
     * such as {@code Asia/Tokyo} or {@code +09:00}, so the stored text is the one that the request sent.
     *
     * @param text the ID of the time zone, or null
     * @return the time zone, or null when there is no text
     * @throws FuhitoException when the text is blank, has spaces around it, or is no time zone in that form
     */
    public static ZoneId unitZoneOf(String text) {
        String checked = Checks.unpaddedText("timeZone", Checks.optionalText("timeZone", text));
        if (checked == null) {
            return null;
        }
        try {
            ZoneId zone = ZoneId.of(checked);
            if (zone.getId().equals(checked)) {
                return zone;
            }
        } catch (DateTimeException e) {
            throw FuhitoException.invalidValue("org_unit.time_zone_invalid", Map.of("value", checked)).causedBy(e);
        }
        throw FuhitoException.invalidValue("org_unit.time_zone_invalid", Map.of("value", checked));
    }

    /**
     * Gives the ID of a time zone.
     *
     * @param zone the time zone, or null
     * @return the ID, or null when there is no time zone
     */
    public static String textOf(ZoneId zone) {
        return zone == null ? null : zone.getId();
    }

    private static boolean nullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private static ZoneId parseZone(String value, String errorCode) {
        try {
            return ZoneId.of(value.strip());
        } catch (DateTimeException e) {
            throw FuhitoException.dataConflict(errorCode, Map.of("value", value)).causedBy(e);
        }
    }

    private static LocalTime parseTime(String value, String errorCode) {
        try {
            return LocalTime.parse(value.strip(), TIME);
        } catch (DateTimeParseException e) {
            throw FuhitoException.dataConflict(errorCode, Map.of("value", value)).causedBy(e);
        }
    }
}
