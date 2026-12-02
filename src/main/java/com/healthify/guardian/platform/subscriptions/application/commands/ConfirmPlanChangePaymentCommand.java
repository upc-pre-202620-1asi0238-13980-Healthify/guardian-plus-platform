package com.healthify.guardian.platform.subscriptions.application.commands;

import java.util.Objects;
import java.util.UUID;

/**
 * The payment of a plan upgrade went through: the subscription moves to {@code newPlanId}.
 */
public record ConfirmPlanChangePaymentCommand(
        UUID subscriptionId,
        UUID newPlanId,
        String externalReference
) {

    public ConfirmPlanChangePaymentCommand {
        Objects.requireNonNull(
                subscriptionId,
                "subscriptionId must not be null"
        );

        Objects.requireNonNull(
                newPlanId,
                "newPlanId must not be null"
        );

        Objects.requireNonNull(
                externalReference,
                "externalReference must not be null"
        );

        if (externalReference.isBlank()) {
            throw new IllegalArgumentException(
                    "externalReference must not be blank"
            );
        }
    }
}
