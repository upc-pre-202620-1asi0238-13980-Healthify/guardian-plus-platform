package com.healthify.guardian.platform.subscriptions.domain.model.commands;

import java.util.UUID;

/**
 * Moves a subscription whose period ended to the plan it scheduled.
 */
public record ApplyScheduledPlanChangeCommand(
        UUID subscriptionId
) {
}
