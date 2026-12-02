package com.healthify.guardian.platform.subscriptions.application.internal.commandservices;

import com.healthify.guardian.platform.iam.interfaces.events.UserAccountAuthenticatedIntegrationEvent;
import com.healthify.guardian.platform.iam.interfaces.events.UserAccountRegisteredIntegrationEvent;
import com.healthify.guardian.platform.shared.application.result.Result;
import com.healthify.guardian.platform.subscriptions.application.commandservices.EntitlementSetCommandService;
import com.healthify.guardian.platform.subscriptions.application.internal.eventhandlers.DefaultPlanAssignmentEventHandler;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.EntitlementSet;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.Subscription;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.AssignDefaultPlanCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.SyncEntitlementsFromPlanCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.entities.Plan;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.BillingCycle;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.Money;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.PlanId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriberId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriptionStatus;
import com.healthify.guardian.platform.subscriptions.domain.repositories.PlanRepository;
import com.healthify.guardian.platform.subscriptions.domain.repositories.SubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Every account starts on Esencial, the free plan, without paying anything.
 */
class SubscriptionDefaultPlanTest {

    private final Plan esencial = plan("Esencial", "0.00");
    private final Plan guardian = plan("Guardian+", "19.00");

    private SubscriptionRepository subscriptionRepository;
    private PlanRepository planRepository;
    private EntitlementSetCommandService entitlementSetCommandService;
    private SubscriptionCommandServiceImpl service;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(SubscriptionRepository.class);
        planRepository = mock(PlanRepository.class);
        entitlementSetCommandService = mock(EntitlementSetCommandService.class);
        service = new SubscriptionCommandServiceImpl(subscriptionRepository, planRepository,
                entitlementSetCommandService);

        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(subscriptionRepository.findCurrentBySubscriberId(any())).thenReturn(Optional.empty());
        when(subscriptionRepository.findActiveBySubscriberId(any())).thenReturn(Optional.empty());
        doReturn(Result.success(new EntitlementSet()))
                .when(entitlementSetCommandService).handle(any(SyncEntitlementsFromPlanCommand.class));
        when(planRepository.findActivePlans()).thenReturn(List.of(guardian, esencial));
        when(planRepository.findById(esencial.getId())).thenReturn(Optional.of(esencial));
        when(planRepository.findById(guardian.getId())).thenReturn(Optional.of(guardian));
    }

    @Test
    void anAccountWithoutASubscriptionGetsEsencialActive() {
        var subscriberId = UUID.randomUUID();

        var subscription = service.handle(new AssignDefaultPlanCommand(subscriberId)).toOptional().orElseThrow();

        assertEquals(esencial.getId(), subscription.getPlanId());
        assertEquals(SubscriptionStatus.ACTIVE, subscription.getStatus());
        verify(entitlementSetCommandService)
                .handle(new SyncEntitlementsFromPlanCommand(subscription.getId().value(), esencial.getId().value()));
    }

    @Test
    void anAccountThatAlreadyHasASubscriptionKeepsIt() {
        var subscriberId = UUID.randomUUID();
        var paid = new Subscription(new SubscriberId(subscriberId), guardian.getId(), Instant.now());
        when(subscriptionRepository.findCurrentBySubscriberId(new SubscriberId(subscriberId)))
                .thenReturn(Optional.of(paid));

        var result = service.handle(new AssignDefaultPlanCommand(subscriberId));

        assertSame(paid, result.toOptional().orElseThrow());
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void withoutAFreePlanNothingIsAssigned() {
        when(planRepository.findActivePlans()).thenReturn(List.of(guardian));

        assertTrue(service.handle(new AssignDefaultPlanCommand(UUID.randomUUID())).isFailure());
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void registeringOrSigningInAssignsTheDefaultPlanAndNeverFails() {
        var commands = mock(com.healthify.guardian.platform.subscriptions.application.commandservices
                .SubscriptionCommandService.class);
        var handler = new DefaultPlanAssignmentEventHandler(commands);
        var accountId = UUID.randomUUID();

        handler.on(new UserAccountRegisteredIntegrationEvent(accountId, "maria@correo.com", Instant.now()));
        when(commands.handle(any(AssignDefaultPlanCommand.class))).thenThrow(new IllegalStateException("db down"));
        // A failure is only logged: the sign-in goes on
        assertDoesNotThrow(() -> handler.on(new UserAccountAuthenticatedIntegrationEvent(accountId, Instant.now())));

        verify(commands, times(2)).handle(new AssignDefaultPlanCommand(accountId));
    }

    private static Plan plan(String name, String price) {
        var plan = new Plan();
        plan.setId(new PlanId(UUID.randomUUID()));
        plan.setName(name);
        plan.setPrice(new Money(new BigDecimal(price), Currency.getInstance("PEN")));
        plan.setBillingCycle(BillingCycle.MONTHLY);
        plan.setActive(true);
        return plan;
    }
}
