package com.healthify.guardian.platform.subscriptions.domain.model.commands;

import java.util.UUID;

/**
 * Gives a subscriber without a current subscription the free plan every account starts with (Esencial).
 */
public record AssignDefaultPlanCommand(
        UUID subscriberId
) {
}
