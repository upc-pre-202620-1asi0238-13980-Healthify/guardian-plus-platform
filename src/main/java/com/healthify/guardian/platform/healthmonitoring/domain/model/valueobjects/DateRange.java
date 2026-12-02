package com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Immutable closed period of days.
 *
 * @param startDate first day, inclusive
 * @param endDate   last day, inclusive
 */
public record DateRange(LocalDate startDate, LocalDate endDate) {

    private static final String INVALID_MESSAGE_KEY = "date-range.invalid";

    public DateRange {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            throw new IllegalArgumentException(INVALID_MESSAGE_KEY);
        }
    }
    /**
     * First instant of the period: the start of {@code startDate} in {@code zone}, the time zone the days are counted in.
     */
    public Instant startInstant(ZoneId zone) {
        return startDate.atStartOfDay(zone).toInstant();
    }

    /**
     * First instant after the period: the start of the day after {@code endDate} in {@code zone}.
     */
    public Instant endInstantExclusive(ZoneId zone) {
        return endDate.plusDays(1).atStartOfDay(zone).toInstant();
    }

    public boolean contains(LocalDate date) {
        return date != null && !date.isBefore(startDate) && !date.isAfter(endDate);

    } 
}
