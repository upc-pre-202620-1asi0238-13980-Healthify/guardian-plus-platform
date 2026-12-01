package com.healthify.guardian.platform.subscriptions.application.commandservices;

import com.healthify.guardian.platform.subscriptions.application.commands.InitiatePlanChangePaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentInitiationResult;

public interface InitiatePlanChangePaymentHandler {

    PaymentInitiationResult handle(
            InitiatePlanChangePaymentCommand command
    );
}
