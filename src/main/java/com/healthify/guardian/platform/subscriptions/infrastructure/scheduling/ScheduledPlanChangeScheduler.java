package com.healthify.guardian.platform.subscriptions.infrastructure.scheduling;

import com.healthify.guardian.platform.subscriptions.application.commandservices.SubscriptionCommandService;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.ApplyScheduledPlanChangeCommand;
import com.healthify.guardian.platform.subscriptions.domain.repositories.SubscriptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Applies the downgrades scheduled for the end of a period once that period is over. Unlike the simulated billing
 * scheduler it charges nothing, so it also runs with Stripe.
 */
@Component
@ConditionalOnProperty(
        name = "subscriptions.plan-change.scheduler.enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class ScheduledPlanChangeScheduler {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(
                    ScheduledPlanChangeScheduler.class
            );

    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionCommandService subscriptionCommandService;

    public ScheduledPlanChangeScheduler(
            SubscriptionRepository subscriptionRepository,
            SubscriptionCommandService subscriptionCommandService
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.subscriptionCommandService = subscriptionCommandService;
    }

    @Scheduled(
            fixedDelayString = "${subscriptions.plan-change.scheduler.delay-ms:60000}",
            initialDelayString = "${subscriptions.plan-change.scheduler.delay-ms:60000}"
    )
    public void applyDuePlanChanges() {
        for (var subscriptionId : subscriptionRepository.findIdsWithScheduledPlanChangeDue(Instant.now())) {
            var result = subscriptionCommandService.handle(
                    new ApplyScheduledPlanChangeCommand(subscriptionId.value())
            );
            if (result.isFailure()) {
                LOGGER.warn("Scheduled plan change not applied. subscriptionId={}", subscriptionId.value());
            } else {
                LOGGER.info("Scheduled plan change applied. subscriptionId={}", subscriptionId.value());
            }
        }
    }
}
