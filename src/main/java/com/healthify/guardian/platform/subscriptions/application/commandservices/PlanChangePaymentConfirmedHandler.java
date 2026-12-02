package com.healthify.guardian.platform.subscriptions.application.commandservices;

import com.healthify.guardian.platform.subscriptions.application.commands.ConfirmPlanChangePaymentCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.Subscription;

public interface PlanChangePaymentConfirmedHandler {

    Subscription handle(
            ConfirmPlanChangePaymentCommand command
    );
}
