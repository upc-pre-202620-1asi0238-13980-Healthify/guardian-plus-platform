package com.healthify.guardian.platform.subscriptions.domain.services;

import com.healthify.guardian.platform.subscriptions.domain.model.entities.Plan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * What moving to a more expensive plan costs in the middle of a period: the price difference for the share of the
 * period still to come, so the days already used of the current plan are not charged twice. From a free plan
 * there is nothing to credit, so the whole new plan is paid and a new period starts.
 */
public final class PlanChangeProration {

    private PlanChangeProration() {
    }

    /**
     * @param minimumCharge the smallest amount the payment provider accepts; a smaller difference is rounded up
     *                      to it, but never above the full price difference
     */
    public static BigDecimal amountToPay(
            Plan currentPlan,
            Plan newPlan,
            Instant periodStart,
            Instant periodEnd,
            Instant now,
            BigDecimal minimumCharge) {

        var newPrice = newPlan.getPrice().amount();
        int scale = newPlan.getPrice().currency().getDefaultFractionDigits();

        if (currentPlan.isFree()) {
            return newPrice.setScale(scale, RoundingMode.HALF_UP);
        }

        var difference = newPrice.subtract(currentPlan.getPrice().amount());
        if (difference.signum() <= 0) {
            throw new IllegalArgumentException("subscription.plan-change.not-an-upgrade");
        }

        long periodSeconds = Duration.between(periodStart, periodEnd).getSeconds();
        long remainingSeconds = Math.max(0, Duration.between(now, periodEnd).getSeconds());
        if (periodSeconds <= 0) {
            throw new IllegalArgumentException("subscription.period.invalid");
        }

        var prorated = difference
                .multiply(BigDecimal.valueOf(Math.min(remainingSeconds, periodSeconds)))
                .divide(BigDecimal.valueOf(periodSeconds), scale, RoundingMode.HALF_UP);

        var floor = minimumCharge.min(difference);
        return prorated.max(floor).setScale(scale, RoundingMode.HALF_UP);
    }

    /**
     * Whether a move from a free plan, which restarts the period instead of keeping it.
     */
    public static boolean startsNewPeriod(Plan currentPlan) {
        return currentPlan.isFree();
    }
}
