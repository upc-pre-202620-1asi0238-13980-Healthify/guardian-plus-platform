package com.healthify.guardian.platform.subscriptions.application.internal.commandservices;

import com.healthify.guardian.platform.shared.application.result.ApplicationError;
import com.healthify.guardian.platform.shared.application.result.Result;
import com.healthify.guardian.platform.shared.infrastructure.i18n.MessageResolver;

import com.healthify.guardian.platform.subscriptions.application.commandservices.SubscriptionCommandService;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.Subscription;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.ActivateSubscriptionCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.CancelSubscriptionCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.ExpireSubscriptionCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.RequestSubscriptionCancellationCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.RequestSubscriptionCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.PlanId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriberId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriptionId;
import com.healthify.guardian.platform.subscriptions.domain.repositories.PlanRepository;
import com.healthify.guardian.platform.subscriptions.domain.repositories.SubscriptionRepository;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.ApplyPlanChangeCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.ApplyScheduledPlanChangeCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.AssignDefaultPlanCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.CancelScheduledPlanChangeCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.entities.Plan;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.RenewSubscriptionCommand;
import com.healthify.guardian.platform.subscriptions.application.commandservices.EntitlementSetCommandService;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.RevokeAllEntitlementsCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.SyncEntitlementsFromPlanCommand;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;
import java.util.function.BiConsumer;

@Service
@Transactional
public class SubscriptionCommandServiceImpl
        implements SubscriptionCommandService {

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final EntitlementSetCommandService entitlementSetCommandService;

    public SubscriptionCommandServiceImpl(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            EntitlementSetCommandService entitlementSetCommandService
    ) {
        this.subscriptionRepository =
                subscriptionRepository;

        this.planRepository =
                planRepository;

        this.entitlementSetCommandService =
                entitlementSetCommandService;
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            RequestSubscriptionCommand command
    ) {

        final String operation =
                "request-subscription";

        try {

            SubscriberId subscriberId =
                    new SubscriberId(
                            command.subscriberId()
                    );

            PlanId planId =
                    new PlanId(
                            command.planId()
                    );

            var plan =
                    planRepository.findById(
                            planId
                    );

            if (plan.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Plan",
                                planId.value().toString()
                        )
                );
            }

            if (!plan.get().isActive()) {

                return Result.failure(
                        ApplicationError.businessRuleViolation(
                                operation,
                                "Selected subscription plan is not active"
                        )
                );
            }

            var existingSubscription =
                    subscriptionRepository
                            .findActiveBySubscriberId(
                                    subscriberId
                            );

            if (existingSubscription.isPresent()) {

                return Result.failure(
                        ApplicationError.businessRuleViolation(
                                operation,
                                "Subscriber already has an active subscription"
                        )
                );
            }

            Instant now =
                    Instant.now();

            Subscription subscription =
                    new Subscription(
                            subscriberId,
                            planId,
                            now
                    );

            Subscription saved =
                    subscriptionRepository
                            .save(subscription);

            // A free plan has nothing to pay, so it starts right away instead of waiting for a payment. Its
            // entitlements belong to the stored subscription, hence after the first save.
            if (plan.get().isFree()) {

                subscription = saved;

                subscription.activate(
                        planId,
                        now,
                        plan.get().getBillingCycle().periodEndFrom(now),
                        now
                );

                var entitlementResult =
                        entitlementSetCommandService.handle(
                                new SyncEntitlementsFromPlanCommand(
                                        subscription.getId().value(),
                                        planId.value()
                                )
                        );

                if (entitlementResult.isFailure()) {

                    return Result.failure(
                            ApplicationError.businessRuleViolation(
                                    operation,
                                    "Unable to synchronize subscription entitlements"
                            )
                    );
                }

                saved =
                        subscriptionRepository
                                .save(subscription);
            }

            return Result.success(
                    saved
            );

        } catch (IllegalArgumentException exception) {

            return Result.failure(
                    ApplicationError.validationError(
                            operation,
                            resolve(exception)
                    )
            );

        } catch (IllegalStateException exception) {

            return Result.failure(
                    ApplicationError.businessRuleViolation(
                            operation,
                            resolve(exception)
                    )
            );
        }
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            AssignDefaultPlanCommand command
    ) {

        var current =
                subscriptionRepository.findCurrentBySubscriberId(
                        new SubscriberId(command.subscriberId())
                );

        // Whoever already has a subscription (even one waiting for its payment) keeps it
        if (current.isPresent()) {
            return Result.success(current.get());
        }

        // The free plan of the catalog: Esencial
        var defaultPlan =
                planRepository.findActivePlans()
                        .stream()
                        .filter(Plan::isFree)
                        .findFirst();

        if (defaultPlan.isEmpty()) {

            return Result.failure(
                    ApplicationError.businessRuleViolation(
                            "assign-default-plan",
                            "The catalog has no active free plan"
                    )
            );
        }

        return handle(
                new RequestSubscriptionCommand(
                        command.subscriberId(),
                        defaultPlan.get().getId().value()
                )
        );
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            ActivateSubscriptionCommand command
    ) {

        final String operation =
                "activate-subscription";

        try {

            SubscriptionId subscriptionId =
                    new SubscriptionId(
                            command.subscriptionId()
                    );

            PlanId planId =
                    new PlanId(
                            command.planId()
                    );

            var subscription =
                    subscriptionRepository
                            .findById(
                                    subscriptionId
                            );

            if (subscription.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Subscription",
                                subscriptionId
                                        .value()
                                        .toString()
                        )
                );
            }

            var plan =
                    planRepository
                            .findById(
                                    planId
                            );

            if (plan.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Plan",
                                planId
                                        .value()
                                        .toString()
                        )
                );
            }

            if (!plan.get().isActive()) {

                return Result.failure(
                        ApplicationError.businessRuleViolation(
                                operation,
                                "Selected subscription plan is not active"
                        )
                );
            }

            Instant now =
                    Instant.now();

            Subscription current =
                    subscription.get();

            current.activate(
                    planId,
                    command.periodStart(),
                    command.periodEnd(),
                    now
            );
            var entitlementResult =
                    entitlementSetCommandService.handle(
                            new SyncEntitlementsFromPlanCommand(
                                    current.getId().value(),
                                    planId.value()
                            )
                    );

            if (entitlementResult.isFailure()) {

                return Result.failure(
                        ApplicationError.businessRuleViolation(
                                operation,
                                "Unable to synchronize subscription entitlements"
                        )
                );
            }

            Subscription saved =
                    subscriptionRepository
                            .save(current);

            return Result.success(
                    saved
            );

        } catch (IllegalArgumentException exception) {

            return Result.failure(
                    ApplicationError.validationError(
                            operation,
                            resolve(exception)
                    )
            );

        } catch (IllegalStateException exception) {

            return Result.failure(
                    ApplicationError.businessRuleViolation(
                            operation,
                            resolve(exception)
                    )
            );
        }
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            RequestSubscriptionCancellationCommand command
    ) {
        return applyToExistingSubscription(
                command.subscriptionId(),
                "request-subscription-cancellation",
                Subscription::requestCancellation,
                false
        );
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            CancelSubscriptionCommand command
    ) {
        return applyToExistingSubscription(
                command.subscriptionId(),
                "cancel-subscription",
                Subscription::cancel,
                true
        );
    }
    @Override
    public Result<Subscription, ApplicationError> handle(
            ApplyPlanChangeCommand command
    ) {

        final String operation =
                "apply-plan-change";

        try {

            SubscriptionId subscriptionId =
                    new SubscriptionId(
                            command.subscriptionId()
                    );

            PlanId newPlanId =
                    new PlanId(
                            command.newPlanId()
                    );

            var subscription =
                    subscriptionRepository.findById(
                            subscriptionId
                    );

            if (subscription.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Subscription",
                                subscriptionId
                                        .value()
                                        .toString()
                        )
                );
            }

            var newPlan =
                    planRepository.findById(
                            newPlanId
                    );

            if (newPlan.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Plan",
                                newPlanId
                                        .value()
                                        .toString()
                        )
                );
            }

            if (!newPlan.get().isActive()) {

                return Result.failure(
                        ApplicationError.businessRuleViolation(
                                operation,
                                "Selected subscription plan is not active"
                        )
                );
            }

            Subscription current =
                    subscription.get();

            var currentPlan =
                    planRepository.findById(
                            current.getPlanId()
                    );

            if (currentPlan.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Plan",
                                current.getPlanId()
                                        .value()
                                        .toString()
                        )
                );
            }

            // A more expensive plan is paid first; its payment applies it right away
            if (!isCheaper(newPlan.get(), currentPlan.get())) {

                return Result.failure(
                        ApplicationError.businessRuleViolation(
                                operation,
                                resolve("subscription.plan-change.requires-payment")
                        )
                );
            }

            // A cheaper plan waits for the end of the period already paid
            current.schedulePlanChange(
                    newPlanId,
                    Instant.now()
            );

            Subscription saved =
                    subscriptionRepository.save(
                            current
                    );

            return Result.success(
                    saved
            );

        } catch (IllegalArgumentException exception) {

            return Result.failure(
                    ApplicationError.validationError(
                            operation,
                            resolve(exception)
                    )
            );

        } catch (IllegalStateException exception) {

            return Result.failure(
                    ApplicationError.businessRuleViolation(
                            operation,
                            resolve(exception)
                    )
            );
        }
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            CancelScheduledPlanChangeCommand command
    ) {
        return applyToExistingSubscription(
                command.subscriptionId(),
                "cancel-scheduled-plan-change",
                Subscription::cancelScheduledPlanChange,
                false
        );
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            ApplyScheduledPlanChangeCommand command
    ) {

        final String operation =
                "apply-scheduled-plan-change";

        try {

            SubscriptionId subscriptionId =
                    new SubscriptionId(
                            command.subscriptionId()
                    );

            var subscription =
                    subscriptionRepository.findById(
                            subscriptionId
                    );

            if (subscription.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Subscription",
                                subscriptionId
                                        .value()
                                        .toString()
                        )
                );
            }

            Subscription current =
                    subscription.get();

            if (!current.hasScheduledPlanChange()) {

                return Result.failure(
                        ApplicationError.businessRuleViolation(
                                operation,
                                resolve("subscription.plan-change.not-scheduled")
                        )
                );
            }

            var newPlan =
                    planRepository.findById(
                            current.getScheduledPlanId()
                    );

            if (newPlan.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Plan",
                                current.getScheduledPlanId()
                                        .value()
                                        .toString()
                        )
                );
            }

            // A free plan starts its next period at once; a paid one waits for its renewal payment
            Instant newPeriodEnd =
                    newPlan.get().isFree()
                            ? newPlan.get()
                            .getBillingCycle()
                            .periodEndFrom(current.getCurrentPeriodEnd())
                            : null;

            current.applyScheduledPlanChange(
                    newPeriodEnd,
                    Instant.now()
            );

            var entitlementResult =
                    entitlementSetCommandService.handle(
                            new SyncEntitlementsFromPlanCommand(
                                    current.getId().value(),
                                    current.getPlanId().value()
                            )
                    );

            if (entitlementResult.isFailure()) {

                return Result.failure(
                        ApplicationError.businessRuleViolation(
                                operation,
                                "Unable to synchronize subscription entitlements"
                        )
                );
            }

            return Result.success(
                    subscriptionRepository.save(
                            current
                    )
            );

        } catch (IllegalArgumentException exception) {

            return Result.failure(
                    ApplicationError.validationError(
                            operation,
                            resolve(exception)
                    )
            );

        } catch (IllegalStateException exception) {

            return Result.failure(
                    ApplicationError.businessRuleViolation(
                            operation,
                            resolve(exception)
                    )
            );
        }
    }

    private static boolean isCheaper(
            Plan plan,
            Plan than
    ) {
        return plan.getPrice()
                .amount()
                .compareTo(
                        than.getPrice().amount()
                ) < 0;
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            ExpireSubscriptionCommand command
    ) {
        return applyToExistingSubscription(
                command.subscriptionId(),
                "expire-subscription",
                Subscription::expire,
                true
        );
    }

    private Result<Subscription, ApplicationError>
    applyToExistingSubscription(
            UUID rawSubscriptionId,
            String operation,
            BiConsumer<Subscription, Instant> action,
            boolean revokeEntitlements
    ){

        try {

            SubscriptionId subscriptionId =
                    new SubscriptionId(
                            rawSubscriptionId
                    );

            var subscription =
                    subscriptionRepository
                            .findById(
                                    subscriptionId
                            );

            if (subscription.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Subscription",
                                subscriptionId
                                        .value()
                                        .toString()
                        )
                );
            }

            Subscription current =
                    subscription.get();

            Instant now =
                    Instant.now();

            action.accept(
                    current,
                    now
            );
            if (revokeEntitlements) {

                var entitlementResult =
                        entitlementSetCommandService.handle(
                                new RevokeAllEntitlementsCommand(
                                        current.getId().value()
                                )
                        );

                if (entitlementResult.isFailure()) {

                    return Result.failure(
                            ApplicationError.businessRuleViolation(
                                    operation,
                                    "Unable to revoke subscription entitlements"
                            )
                    );
                }
            }

            Subscription saved =
                    subscriptionRepository
                            .save(current);

            return Result.success(
                    saved
            );

        } catch (IllegalArgumentException exception) {

            return Result.failure(
                    ApplicationError.validationError(
                            operation,
                            resolve(exception)
                    )
            );

        } catch (IllegalStateException exception) {

            return Result.failure(
                    ApplicationError.businessRuleViolation(
                            operation,
                            resolve(exception)
                    )
            );
        }
    }

    private static String resolve(
            RuntimeException exception
    ) {
        return resolve(
                exception.getMessage()
        );
    }

    private static String resolve(
            String messageKey
    ) {
        return MessageResolver.resolveOrDefault(
                messageKey,
                messageKey
        );
    }

    @Override
    public Result<Subscription, ApplicationError> handle(
            RenewSubscriptionCommand command
    ) {

        final String operation =
                "renew-subscription";

        try {

            SubscriptionId subscriptionId =
                    new SubscriptionId(
                            command.subscriptionId()
                    );

            var subscription =
                    subscriptionRepository.findById(
                            subscriptionId
                    );

            if (subscription.isEmpty()) {

                return Result.failure(
                        ApplicationError.notFound(
                                "Subscription",
                                subscriptionId
                                        .value()
                                        .toString()
                        )
                );
            }

            Subscription current =
                    subscription.get();

            current.renew(
                    command.newPeriodEnd(),
                    Instant.now()
            );

            Subscription saved =
                    subscriptionRepository.save(
                            current
                    );

            return Result.success(
                    saved
            );

        } catch (IllegalArgumentException exception) {

            return Result.failure(
                    ApplicationError.validationError(
                            operation,
                            resolve(exception)
                    )
            );

        } catch (IllegalStateException exception) {

            return Result.failure(
                    ApplicationError.businessRuleViolation(
                            operation,
                            resolve(exception)
                    )
            );
        }
    }
}