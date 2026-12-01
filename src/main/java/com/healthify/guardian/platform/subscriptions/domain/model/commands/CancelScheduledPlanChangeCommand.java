package com.healthify.guardian.platform.subscriptions.domain.model.commands;

import java.util.UUID;

/**
 * Drops the downgrade a subscription has scheduled for the end of its period.
 */
public record CancelScheduledPlanChangeCommand(
        UUID subscriptionId
) {
}
