package com.healthify.guardian.platform.subscriptions.domain.model.valueobjects;

import java.time.Instant;
import java.time.ZoneOffset;

public enum BillingCycle {
    MONTHLY,
    ANNUAL;

    /**
     * End of a billing period that starts at {@code periodStart}: one calendar month or year later (UTC).
     */
    public Instant periodEndFrom(Instant periodStart) {
        var start = periodStart.atZone(ZoneOffset.UTC);
        return switch (this) {
            case MONTHLY -> start.plusMonths(1).toInstant();
            case ANNUAL -> start.plusYears(1).toInstant();
        };
    }
}