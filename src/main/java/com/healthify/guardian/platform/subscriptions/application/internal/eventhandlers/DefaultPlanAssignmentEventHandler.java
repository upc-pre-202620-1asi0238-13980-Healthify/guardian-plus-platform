package com.healthify.guardian.platform.subscriptions.application.internal.eventhandlers;

import com.healthify.guardian.platform.iam.interfaces.events.UserAccountAuthenticatedIntegrationEvent;
import com.healthify.guardian.platform.iam.interfaces.events.UserAccountRegisteredIntegrationEvent;
import com.healthify.guardian.platform.subscriptions.application.commandservices.SubscriptionCommandService;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.AssignDefaultPlanCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

/**
 * Every account starts on the free plan (Esencial): it is given when the account is registered, and when an account
 * that still has none signs in (one created before this rule). It runs once the account is stored and in its own
 * transaction, so a failure here never undoes a registration or a sign-in.
 */
@Service
public class DefaultPlanAssignmentEventHandler {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(
                    DefaultPlanAssignmentEventHandler.class
            );

    private final SubscriptionCommandService subscriptionCommandService;

    public DefaultPlanAssignmentEventHandler(
            SubscriptionCommandService subscriptionCommandService
    ) {
        this.subscriptionCommandService = subscriptionCommandService;
    }

    @TransactionalEventListener(fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(UserAccountRegisteredIntegrationEvent event) {
        assignDefaultPlan(event.userAccountId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(UserAccountAuthenticatedIntegrationEvent event) {
        assignDefaultPlan(event.userAccountId());
    }

    private void assignDefaultPlan(UUID userAccountId) {
        try {
            var result = subscriptionCommandService.handle(new AssignDefaultPlanCommand(userAccountId));
            if (result.isFailure()) {
                LOGGER.warn("Default plan not assigned. userAccountId={}", userAccountId);
            }
        } catch (RuntimeException exception) {
            LOGGER.warn("Default plan not assigned. userAccountId={}, reason={}", userAccountId,
                    exception.getMessage());
        }
    }
}
