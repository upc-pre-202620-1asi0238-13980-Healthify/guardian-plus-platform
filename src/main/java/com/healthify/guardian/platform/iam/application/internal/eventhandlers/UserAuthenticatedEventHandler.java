package com.healthify.guardian.platform.iam.application.internal.eventhandlers;

import com.healthify.guardian.platform.iam.domain.model.events.UserAuthenticatedEvent;
import com.healthify.guardian.platform.iam.interfaces.events.UserAccountAuthenticatedIntegrationEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Announces to other contexts that an account signed in.
 */
@Service
public class UserAuthenticatedEventHandler {

    private final ApplicationEventPublisher eventPublisher;

    public UserAuthenticatedEventHandler(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    @EventListener
    public void on(UserAuthenticatedEvent event) {
        eventPublisher.publishEvent(new UserAccountAuthenticatedIntegrationEvent(
                event.userAccountId().value(), event.authenticatedAt()));
    }
}
