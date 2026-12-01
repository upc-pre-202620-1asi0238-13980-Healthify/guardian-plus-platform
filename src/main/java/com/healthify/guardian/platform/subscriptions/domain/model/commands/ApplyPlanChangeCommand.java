package com.healthify.guardian.platform.subscriptions.domain.model.commands;

import java.util.UUID;

/**
 * Asks to move an active subscription to a cheaper plan, which takes effect when the current period ends. A more
 * expensive plan is paid first instead (see InitiatePlanChangePaymentCommand).
 */
public record ApplyPlanChangeCommand(
        UUID subscriptionId,
        UUID newPlanId
) {
}