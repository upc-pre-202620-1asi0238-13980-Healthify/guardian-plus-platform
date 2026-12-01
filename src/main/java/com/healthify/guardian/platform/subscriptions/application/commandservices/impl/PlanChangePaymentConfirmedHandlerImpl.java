package com.healthify.guardian.platform.subscriptions.application.commandservices.impl;

import com.healthify.guardian.platform.subscriptions.application.commands.ConfirmPlanChangePaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.commandservices.EntitlementSetCommandService;
import com.healthify.guardian.platform.subscriptions.application.commandservices.PlanChangePaymentConfirmedHandler;
import com.healthify.guardian.platform.subscriptions.application.exceptions.SubscriptionPaymentException;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.Subscription;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.SyncEntitlementsFromPlanCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.entities.Plan;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.PlanId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriptionId;
import com.healthify.guardian.platform.subscriptions.domain.repositories.PlanRepository;
import com.healthify.guardian.platform.subscriptions.domain.repositories.SubscriptionRepository;
import com.healthify.guardian.platform.subscriptions.domain.services.PlanChangeProration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;

/**
 * Moves the subscription to the plan whose difference was just paid, with that plan's entitlements. A repeated
 * confirmation of the same payment changes nothing.
 */
@Service
@Transactional
public class PlanChangePaymentConfirmedHandlerImpl
        implements PlanChangePaymentConfirmedHandler {

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final EntitlementSetCommandService entitlementSetCommandService;

    public PlanChangePaymentConfirmedHandlerImpl(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            EntitlementSetCommandService entitlementSetCommandService
    ) {
        this.subscriptionRepository =
                Objects.requireNonNull(subscriptionRepository);

        this.planRepository =
                Objects.requireNonNull(planRepository);

        this.entitlementSetCommandService =
                Objects.requireNonNull(entitlementSetCommandService);
    }

    @Override
    public Subscription handle(
            ConfirmPlanChangePaymentCommand command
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

        PlanId newPlanId = new PlanId(command.newPlanId());

        if (subscription.getPlanId().equals(newPlanId)) {
            return subscription;
        }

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
                        .findById(newPlanId)
                        .orElseThrow(
                                () -> new SubscriptionPaymentException(
                                        "Selected plan not found"
                                )
                        );

        Instant now = Instant.now();

        try {
            if (PlanChangeProration.startsNewPeriod(currentPlan)) {
                subscription.upgradePlan(
                        newPlanId,
                        now,
                        newPlan.getBillingCycle().periodEndFrom(now),
                        now
                );
            } else {
                subscription.upgradePlan(newPlanId, null, null, now);
            }
        } catch (IllegalStateException | IllegalArgumentException exception) {
            throw new SubscriptionPaymentException(
                    "The subscription can no longer move to the paid plan"
            );
        }

        entitlementSetCommandService.handle(
                new SyncEntitlementsFromPlanCommand(
                        subscription.getId().value(),
                        newPlanId.value()
                )
        );

        return subscriptionRepository.save(subscription);
    }
}
