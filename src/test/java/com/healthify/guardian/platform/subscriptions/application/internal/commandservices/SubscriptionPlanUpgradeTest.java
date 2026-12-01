package com.healthify.guardian.platform.subscriptions.application.internal.commandservices;

import com.healthify.guardian.platform.shared.application.result.Result;
import com.healthify.guardian.platform.subscriptions.application.commands.ConfirmPlanChangePaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.commands.InitiatePlanChangePaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.commands.InitiateRenewalPaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.commandservices.EntitlementSetCommandService;
import com.healthify.guardian.platform.subscriptions.application.commandservices.impl.InitiatePlanChangePaymentHandlerImpl;
import com.healthify.guardian.platform.subscriptions.application.commandservices.impl.InitiateRenewalPaymentHandlerImpl;
import com.healthify.guardian.platform.subscriptions.application.commandservices.impl.PlanChangePaymentConfirmedHandlerImpl;
import com.healthify.guardian.platform.subscriptions.application.exceptions.SubscriptionPaymentException;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentInitiationResult;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentProvider;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentPurpose;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentRequest;
import com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentStatus;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.EntitlementSet;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.Subscription;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.RequestSubscriptionCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.SyncEntitlementsFromPlanCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.entities.Plan;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.BillingCycle;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.Money;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.PlanId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriberId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriptionId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriptionStatus;
import com.healthify.guardian.platform.subscriptions.domain.repositories.PlanRepository;
import com.healthify.guardian.platform.subscriptions.domain.repositories.SubscriptionRepository;
import com.healthify.guardian.platform.subscriptions.domain.services.PlanChangeProration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Currency;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Moving to a more expensive plan (paid now, prorated) and choosing a free plan (no payment at all).
 */
class SubscriptionPlanUpgradeTest {

    private static final BigDecimal MINIMUM_CHARGE = new BigDecimal("2.00");

    private final UUID esencialId = UUID.randomUUID();
    private final UUID guardianId = UUID.randomUUID();
    private final UUID proId = UUID.randomUUID();

    private SubscriptionRepository subscriptionRepository;
    private PlanRepository planRepository;
    private EntitlementSetCommandService entitlementSetCommandService;
    private PaymentProvider paymentProvider;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(SubscriptionRepository.class);
        planRepository = mock(PlanRepository.class);
        entitlementSetCommandService = mock(EntitlementSetCommandService.class);
        paymentProvider = mock(PaymentProvider.class);

        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(invocation -> invocation.getArgument(0));
        doReturn(Result.success(new EntitlementSet()))
                .when(entitlementSetCommandService).handle(any(SyncEntitlementsFromPlanCommand.class));
        when(paymentProvider.initiatePayment(any(PaymentRequest.class)))
                .thenReturn(new PaymentInitiationResult("stripe", "pi_test", PaymentStatus.PENDING, "secret"));

        for (var plan : new Plan[]{plan(esencialId, "0.00"), plan(guardianId, "19.00"), plan(proId, "39.00")}) {
            when(planRepository.findById(plan.getId())).thenReturn(Optional.of(plan));
        }
    }

    @Test
    void chargesOnlyTheDifferenceForTheRestOfThePeriod() {
        var start = Instant.parse("2026-11-01T00:00:00Z");
        var end = Instant.parse("2026-12-01T00:00:00Z");
        var halfway = Instant.parse("2026-11-16T00:00:00Z");

        var amount = PlanChangeProration.amountToPay(
                plan(guardianId, "19.00"), plan(proId, "39.00"), start, end, halfway, MINIMUM_CHARGE);

        // (39 - 19) for half of the month
        assertEquals(new BigDecimal("10.00"), amount);
    }

    @Test
    void neverChargesLessThanTheProviderMinimumNorMoreThanTheDifference() {
        var start = Instant.parse("2026-11-01T00:00:00Z");
        var end = Instant.parse("2026-12-01T00:00:00Z");
        var lastMinute = end.minusSeconds(60);

        assertEquals(new BigDecimal("2.00"), PlanChangeProration.amountToPay(
                plan(guardianId, "19.00"), plan(proId, "39.00"), start, end, lastMinute, MINIMUM_CHARGE));
        assertEquals(new BigDecimal("1.00"), PlanChangeProration.amountToPay(
                plan(guardianId, "19.00"), plan(proId, "20.00"), start, end, lastMinute, MINIMUM_CHARGE));
    }

    @Test
    void fromAFreePlanTheWholePlanIsPaid() {
        var start = Instant.parse("2026-11-01T00:00:00Z");
        var end = Instant.parse("2026-12-01T00:00:00Z");

        assertEquals(new BigDecimal("39.00"), PlanChangeProration.amountToPay(
                plan(esencialId, "0.00"), plan(proId, "39.00"), start, end, start.plusSeconds(10), MINIMUM_CHARGE));
        assertTrue(PlanChangeProration.startsNewPeriod(plan(esencialId, "0.00")));
    }

    @Test
    void initiatesAPlanChangePaymentForTheNewPlan() {
        var subscription = activeSubscription(guardianId, Instant.now().minus(Duration.ofDays(15)),
                Instant.now().plus(Duration.ofDays(15)));
        when(subscriptionRepository.findById(subscription.getId())).thenReturn(Optional.of(subscription));

        initiateHandler().handle(new InitiatePlanChangePaymentCommand(subscription.getId().value(), proId));

        var captor = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(paymentProvider).initiatePayment(captor.capture());
        assertEquals(PaymentPurpose.PLAN_CHANGE, captor.getValue().purpose());
        assertEquals(proId, captor.getValue().planId());
        assertEquals(new BigDecimal("10.00"), captor.getValue().amount());
        // Nothing changes before the payment is confirmed
        assertEquals(new PlanId(guardianId), subscription.getPlanId());
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void doesNotChargeForACheaperPlanNorAScheduledCancellation() {
        var subscription = activeSubscription(proId, Instant.now().minus(Duration.ofDays(1)),
                Instant.now().plus(Duration.ofDays(29)));
        when(subscriptionRepository.findById(subscription.getId())).thenReturn(Optional.of(subscription));

        assertThrows(SubscriptionPaymentException.class, () -> initiateHandler().handle(
                new InitiatePlanChangePaymentCommand(subscription.getId().value(), guardianId)));

        subscription.setPlanId(new PlanId(guardianId));
        subscription.scheduleCancellation(Instant.now());
        assertThrows(SubscriptionPaymentException.class, () -> initiateHandler().handle(
                new InitiatePlanChangePaymentCommand(subscription.getId().value(), proId)));

        verifyNoInteractions(paymentProvider);
    }

    @Test
    void aConfirmedPaymentMovesToTheNewPlanAndKeepsThePeriod() {
        var start = Instant.now().minus(Duration.ofDays(15));
        var end = Instant.now().plus(Duration.ofDays(15));
        var subscription = activeSubscription(guardianId, start, end);
        subscription.schedulePlanChange(new PlanId(esencialId), Instant.now());
        when(subscriptionRepository.findById(subscription.getId())).thenReturn(Optional.of(subscription));

        var command = new ConfirmPlanChangePaymentCommand(subscription.getId().value(), proId, "pi_test");
        confirmHandler().handle(command);
        // The same payment confirmed twice changes nothing more
        confirmHandler().handle(command);

        assertEquals(new PlanId(proId), subscription.getPlanId());
        assertEquals(start, subscription.getCurrentPeriodStart());
        assertEquals(end, subscription.getCurrentPeriodEnd());
        // A downgrade scheduled before is dropped by the upgrade
        assertNull(subscription.getScheduledPlanId());
        verify(entitlementSetCommandService, times(1))
                .handle(new SyncEntitlementsFromPlanCommand(subscription.getId().value(), proId));
    }

    @Test
    void aConfirmedPaymentFromAFreePlanStartsANewPeriod() {
        var subscription = activeSubscription(esencialId, Instant.now().minus(Duration.ofDays(20)),
                Instant.now().plus(Duration.ofDays(10)));
        when(subscriptionRepository.findById(subscription.getId())).thenReturn(Optional.of(subscription));

        confirmHandler().handle(new ConfirmPlanChangePaymentCommand(subscription.getId().value(), proId, "pi_test"));

        assertEquals(new PlanId(proId), subscription.getPlanId());
        assertTrue(subscription.getCurrentPeriodStart().isAfter(Instant.now().minusSeconds(60)));
        assertEquals(BillingCycle.MONTHLY.periodEndFrom(subscription.getCurrentPeriodStart()),
                subscription.getCurrentPeriodEnd());
    }

    @Test
    void aFreePlanStartsRightAwayWithoutPayment() {
        var service = new SubscriptionCommandServiceImpl(subscriptionRepository, planRepository,
                entitlementSetCommandService);
        var subscriberId = UUID.randomUUID();
        when(subscriptionRepository.findActiveBySubscriberId(new SubscriberId(subscriberId)))
                .thenReturn(Optional.empty());

        var result = service.handle(new RequestSubscriptionCommand(subscriberId, esencialId));

        var subscription = result.toOptional().orElseThrow();
        assertEquals(SubscriptionStatus.ACTIVE, subscription.getStatus());
        assertNotNull(subscription.getCurrentPeriodEnd());
        verify(entitlementSetCommandService)
                .handle(new SyncEntitlementsFromPlanCommand(subscription.getId().value(), esencialId));
    }

    @Test
    void aScheduledDowngradeBlocksRenewalAndIsDroppedByACancellation() {
        var subscription = activeSubscription(proId, Instant.now().minus(Duration.ofDays(1)),
                Instant.now().plus(Duration.ofDays(29)));
        subscription.schedulePlanChange(new PlanId(guardianId), Instant.now());

        assertThrows(IllegalStateException.class,
                () -> subscription.renew(subscription.getCurrentPeriodEnd().plus(Duration.ofDays(30)), Instant.now()));

        // Nor is a renewal charged for the plan about to be left
        when(subscriptionRepository.findById(subscription.getId())).thenReturn(Optional.of(subscription));
        assertThrows(SubscriptionPaymentException.class, () ->
                new InitiateRenewalPaymentHandlerImpl(subscriptionRepository, planRepository, paymentProvider)
                        .handle(new InitiateRenewalPaymentCommand(subscription.getId().value())));
        verifyNoInteractions(paymentProvider);

        subscription.requestCancellation(Instant.now());
        assertNull(subscription.getScheduledPlanId());
    }

    private InitiatePlanChangePaymentHandlerImpl initiateHandler() {
        return new InitiatePlanChangePaymentHandlerImpl(subscriptionRepository, planRepository, paymentProvider,
                MINIMUM_CHARGE);
    }

    private PlanChangePaymentConfirmedHandlerImpl confirmHandler() {
        return new PlanChangePaymentConfirmedHandlerImpl(subscriptionRepository, planRepository,
                entitlementSetCommandService);
    }

    private static Plan plan(UUID id, String price) {
        var plan = new Plan();
        plan.setId(new PlanId(id));
        plan.setName("Plan " + price);
        plan.setPrice(new Money(new BigDecimal(price), Currency.getInstance("PEN")));
        plan.setBillingCycle(BillingCycle.MONTHLY);
        plan.setActive(true);
        return plan;
    }

    private static Subscription activeSubscription(UUID planId, Instant start, Instant end) {
        var subscription = new Subscription();
        subscription.setId(new SubscriptionId(UUID.randomUUID()));
        subscription.setSubscriberId(new SubscriberId(UUID.randomUUID()));
        subscription.setPlanId(new PlanId(planId));
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setCurrentPeriodStart(start);
        subscription.setCurrentPeriodEnd(end);
        subscription.setCreatedAt(start);
        subscription.setUpdatedAt(start);
        return subscription;
    }
}
