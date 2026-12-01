package com.healthify.guardian.platform.subscriptions.application.commandservices.impl;

import com.healthify.guardian.platform.subscriptions.application.commands.InitiatePlanChangePaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.commandservices.InitiatePlanChangePaymentHandler;
import com.healthify.guardian.platform.subscriptions.application.exceptions.SubscriptionPaymentException;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentInitiationResult;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentProvider;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentPurpose;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentRequest;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.Subscription;
import com.healthify.guardian.platform.subscriptions.domain.model.entities.Plan;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.PlanId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriptionId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriptionStatus;
import com.healthify.guardian.platform.subscriptions.domain.repositories.PlanRepository;
import com.healthify.guardian.platform.subscriptions.domain.repositories.SubscriptionRepository;
import com.healthify.guardian.platform.subscriptions.domain.services.PlanChangeProration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * Starts the payment to move an active subscription to a more expensive plan: the price difference for the rest
 * of the period (see {@link PlanChangeProration}). Nothing changes until the payment is confirmed.
 */
@Service
@Transactional(readOnly = true)
public class InitiatePlanChangePaymentHandlerImpl
        implements InitiatePlanChangePaymentHandler {

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final PaymentProvider paymentProvider;
    private final BigDecimal minimumCharge;

    public InitiatePlanChangePaymentHandlerImpl(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            PaymentProvider paymentProvider,
            @Value("${subscriptions.billing.minimum-charge:2.00}")
            BigDecimal minimumCharge
    ) {
        this.subscriptionRepository =
                Objects.requireNonNull(subscriptionRepository);

        this.planRepository =
                Objects.requireNonNull(planRepository);

        this.paymentProvider =
                Objects.requireNonNull(paymentProvider);

        this.minimumCharge =
                Objects.requireNonNull(minimumCharge);
    }

    @Override
    public PaymentInitiationResult handle(
            InitiatePlanChangePaymentCommand command
    ) {

        Objects.requireNonNull(
                command,
                "command must not be null"
        );

        Subscription subscription =
                subscriptionRepository
                        .findById(
                                new SubscriptionId(
                                        command.subscriptionId()
                                )
                        )
                        .orElseThrow(
                                () -> new SubscriptionPaymentException(
                                        "Subscription not found"
                                )
                        );

        Instant now = Instant.now();

        validateSubscription(subscription, now);

        Plan currentPlan =
                planRepository
                        .findById(subscription.getPlanId())
                        .orElseThrow(
                                () -> new SubscriptionPaymentException(
                                        "Subscription plan not found"
                                )
                        );

        Plan newPlan =
                planRepository
                        .findById(new PlanId(command.newPlanId()))
                        .orElseThrow(
                                () -> new SubscriptionPaymentException(
                                        "Selected plan not found"
                                )
                        );

        validatePlans(currentPlan, newPlan);

        BigDecimal amount =
                PlanChangeProration.amountToPay(
                        currentPlan,
                        newPlan,
                        subscription.getCurrentPeriodStart(),
                        subscription.getCurrentPeriodEnd(),
                        now,
                        minimumCharge
                );

        PaymentRequest request =
                new PaymentRequest(
                        subscription.getId().value(),
                        subscription.getSubscriberId().value(),
                        newPlan.getId().value(),
                        amount,
                        newPlan.getPrice().currency(),
                        PaymentPurpose.PLAN_CHANGE
                );

        return paymentProvider.initiatePayment(request);
    }

    private void validateSubscription(
            Subscription subscription,
            Instant now
    ) {

        if (subscription.getStatus()
                != SubscriptionStatus.ACTIVE) {

            throw new SubscriptionPaymentException(
                    "Only an active subscription can move to another plan"
            );
        }

        if (subscription.getCurrentPeriodStart() == null
                || subscription.getCurrentPeriodEnd() == null
                || !subscription.getCurrentPeriodEnd().isAfter(now)) {

            throw new SubscriptionPaymentException(
                    "The current period is over: renew the subscription first"
            );
        }
    }

    private void validatePlans(
            Plan currentPlan,
            Plan newPlan
    ) {

        if (!newPlan.isActive()) {
            throw new SubscriptionPaymentException(
                    "Selected plan is not active"
            );
        }

        if (newPlan.getPrice()
                .amount()
                .compareTo(currentPlan.getPrice().amount()) <= 0) {

            throw new SubscriptionPaymentException(
                    "Only a more expensive plan is paid now; a cheaper one is scheduled for the end of the period"
            );
        }
    }
}
