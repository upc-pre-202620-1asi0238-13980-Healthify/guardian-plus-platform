package com.healthify.guardian.platform.subscriptions.application.commands;

import java.util.Objects;
import java.util.UUID;

/**
 * Asks to pay for moving an active subscription to a more expensive plan.
 */
public record InitiatePlanChangePaymentCommand(
        UUID subscriptionId,
        UUID newPlanId
) {

    public InitiatePlanChangePaymentCommand {
        Objects.requireNonNull(
                subscriptionId,
                "subscriptionId must not be null"
        );

        Objects.requireNonNull(
                newPlanId,
                "newPlanId must not be null"
        );
    }
}
