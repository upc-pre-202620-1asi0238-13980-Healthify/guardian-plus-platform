package com.healthify.guardian.platform.subscriptions.application.outboundservices;

public enum PaymentPurpose {

    SUBSCRIPTION_ACTIVATION,
    SUBSCRIPTION_RENEWAL,
    /**
     * The difference to move an active subscription to a more expensive plan; the payment's plan is the new one.
     */
    PLAN_CHANGE
}