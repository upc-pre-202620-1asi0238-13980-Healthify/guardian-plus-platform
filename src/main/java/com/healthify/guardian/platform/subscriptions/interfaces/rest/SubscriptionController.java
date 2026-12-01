package com.healthify.guardian.platform.subscriptions.interfaces.rest;

import com.healthify.guardian.platform.shared.application.result.ApplicationError;
import com.healthify.guardian.platform.shared.application.result.Result;
import com.healthify.guardian.platform.subscriptions.application.commands.InitiatePlanChangePaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.commands.InitiateRenewalPaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.commands.InitiateSubscriptionPaymentCommand;
import com.healthify.guardian.platform.subscriptions.application.commandservices.InitiatePlanChangePaymentHandler;
import com.healthify.guardian.platform.subscriptions.application.commandservices.InitiateRenewalPaymentHandler;
import com.healthify.guardian.platform.subscriptions.application.commandservices.InitiateSubscriptionPaymentHandler;
import com.healthify.guardian.platform.subscriptions.application.commandservices.SubscriptionCommandService;
import com.healthify.guardian.platform.subscriptions.application.queryservices.SubscriptionApplicationQueryService;
import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.Subscription;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.ApplyPlanChangeCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.CancelScheduledPlanChangeCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.RequestSubscriptionCancellationCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.commands.RequestSubscriptionCommand;
import com.healthify.guardian.platform.subscriptions.domain.model.queries.GetAvailableEntitlementsQuery;
import com.healthify.guardian.platform.subscriptions.domain.model.queries.GetSubscriptionStatusQuery;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.resources.ApiErrorResource;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.resources.ChangeSubscriptionPlanResource;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.resources.EntitlementSetResource;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.resources.PaymentInitiationResource;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.resources.PlanChangePaymentResource;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.resources.RequestSubscriptionResource;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.resources.SubscriptionResource;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.transform.EntitlementSetResourceFromEntityAssembler;
import com.healthify.guardian.platform.subscriptions.interfaces.rest.transform.SubscriptionResourceFromEntityAssembler;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/subscriptions")
@Tag(
        name = "Subscriptions",
        description = "Guardian+ subscription lifecycle operations"
)
public class SubscriptionController {

    private final SubscriptionCommandService
            subscriptionCommandService;

    private final SubscriptionApplicationQueryService
            subscriptionQueryService;

    private final InitiateSubscriptionPaymentHandler
            initiateSubscriptionPaymentHandler;

    private final InitiateRenewalPaymentHandler
            initiateRenewalPaymentHandler;

    private final InitiatePlanChangePaymentHandler
            initiatePlanChangePaymentHandler;

    public SubscriptionController(
            SubscriptionCommandService subscriptionCommandService,
            SubscriptionApplicationQueryService subscriptionQueryService,
            InitiateSubscriptionPaymentHandler initiateSubscriptionPaymentHandler,
            InitiateRenewalPaymentHandler initiateRenewalPaymentHandler,
            InitiatePlanChangePaymentHandler initiatePlanChangePaymentHandler
    ) {
        this.subscriptionCommandService =
                subscriptionCommandService;

        this.subscriptionQueryService =
                subscriptionQueryService;

        this.initiateSubscriptionPaymentHandler =
                initiateSubscriptionPaymentHandler;

        this.initiateRenewalPaymentHandler =
                initiateRenewalPaymentHandler;

        this.initiatePlanChangePaymentHandler =
                initiatePlanChangePaymentHandler;
    }

    @PostMapping
    @Operation(
            summary = "Request a subscription",
            description = "Creates a subscription request in PENDING status"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "Subscription request created"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid request or business rule violation"
            )
    })
    public ResponseEntity<?> requestSubscription(
            @Valid
            @RequestBody
            RequestSubscriptionResource resource
    ) {

        var result =
                subscriptionCommandService.handle(
                        new RequestSubscriptionCommand(
                                resource.subscriberId(),
                                resource.planId()
                        )
                );

        if (result.isFailure()) {
            return toSubscriptionResponse(result);
        }

        var subscription =
                result.toOptional()
                        .orElseThrow();

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(
                        SubscriptionResourceFromEntityAssembler
                                .toResourceFromEntity(
                                        subscription
                                )
                );
    }

    @PostMapping("/{subscriptionId}/payment")
    @Operation(
            summary = "Initiate subscription payment",
            description = """
                    Initiates the payment required to activate
                    a pending subscription.
                    """
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Payment initiated"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Payment cannot be initiated"
            )
    })
    public ResponseEntity<PaymentInitiationResource>
    initiateSubscriptionPayment(
            @PathVariable UUID subscriptionId
    ) {

        var payment =
                initiateSubscriptionPaymentHandler.handle(
                        new InitiateSubscriptionPaymentCommand(
                                subscriptionId
                        )
                );

        return ResponseEntity.ok(
                toPaymentInitiationResource(payment)
        );
    }

    @PostMapping("/{subscriptionId}/renewal/payment")
    @Operation(
            summary = "Initiate subscription renewal payment",
            description = """
                    Initiates the payment required to renew
                    an active subscription.
                    """
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Renewal payment initiated"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Renewal payment cannot be initiated"
            )
    })
    public ResponseEntity<PaymentInitiationResource>
    initiateRenewalPayment(
            @PathVariable UUID subscriptionId
    ) {

        var payment =
                initiateRenewalPaymentHandler.handle(
                        new InitiateRenewalPaymentCommand(
                                subscriptionId
                        )
                );

        return ResponseEntity.ok(
                toPaymentInitiationResource(payment)
        );
    }

    @PostMapping("/{subscriptionId}/plan-change/payment")
    @Operation(
            summary = "Initiate a plan upgrade payment",
            description = """
                    Initiates the payment to move an active subscription to a more
                    expensive plan: the price difference for the rest of the current
                    period (the whole plan when coming from a free one). The plan
                    changes once the payment is confirmed.
                    """
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Plan change payment initiated"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "The plan change cannot be paid"
            )
    })
    public ResponseEntity<PaymentInitiationResource>
    initiatePlanChangePayment(
            @PathVariable UUID subscriptionId,

            @Valid
            @RequestBody
            PlanChangePaymentResource resource
    ) {

        var payment =
                initiatePlanChangePaymentHandler.handle(
                        new InitiatePlanChangePaymentCommand(
                                subscriptionId,
                                resource.newPlanId()
                        )
                );

        return ResponseEntity.ok(
                toPaymentInitiationResource(payment)
        );
    }

    @DeleteMapping("/{subscriptionId}/scheduled-plan-change")
    @Operation(
            summary = "Cancel a scheduled plan change",
            description = "Keeps the current plan after the period ends instead of the downgrade scheduled for then"
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Scheduled plan change cancelled"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "No plan change is scheduled"
            )
    })
    public ResponseEntity<?> cancelScheduledPlanChange(
            @PathVariable UUID subscriptionId
    ) {
        return toSubscriptionResponse(
                subscriptionCommandService.handle(
                        new CancelScheduledPlanChangeCommand(
                                subscriptionId
                        )
                )
        );
    }

    @PatchMapping("/{subscriptionId}/plan")
    @Operation(
            summary = "Schedule a plan downgrade",
            description = """
                    Schedules an active subscription to move to a cheaper plan when its
                    current period ends, so the period already paid keeps its plan. A
                    more expensive plan is paid first instead, through
                    /plan-change/payment.
                    """
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Plan change scheduled"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid plan change"
            )
    })
    public ResponseEntity<?> changePlan(
            @PathVariable UUID subscriptionId,

            @Valid
            @RequestBody
            ChangeSubscriptionPlanResource resource
    ) {

        return toSubscriptionResponse(
                subscriptionCommandService.handle(
                        new ApplyPlanChangeCommand(
                                subscriptionId,
                                resource.newPlanId()
                        )
                )
        );
    }

    // A failure answers with its reason, so the app can show why
    private static ResponseEntity<?> toSubscriptionResponse(
            Result<Subscription, ApplicationError> result
    ) {
        if (result instanceof Result.Failure<Subscription, ApplicationError> failure) {
            var error = failure.error();
            return ResponseEntity
                    .badRequest()
                    .body(
                            ApiErrorResource.badRequest(
                                    error.details() != null
                                            ? error.details()
                                            : error.message()
                            )
                    );
        }

        return ResponseEntity.ok(
                SubscriptionResourceFromEntityAssembler
                        .toResourceFromEntity(
                                result.toOptional().orElseThrow()
                        )
        );
    }

    @PostMapping("/{subscriptionId}/cancellation")
    @Operation(
            summary = "Request subscription cancellation",
            description = """
                    Schedules an active subscription for cancellation
                    at the end of its current billing period.
                    """
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Cancellation scheduled"
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Cancellation cannot be scheduled"
            )
    })
    public ResponseEntity<SubscriptionResource> requestCancellation(
            @PathVariable UUID subscriptionId
    ) {

        var result =
                subscriptionCommandService.handle(
                        new RequestSubscriptionCancellationCommand(
                                subscriptionId
                        )
                );

        if (result.isFailure()) {
            return ResponseEntity
                    .badRequest()
                    .build();
        }

        var subscription =
                result.toOptional()
                        .orElseThrow();

        return ResponseEntity.ok(
                SubscriptionResourceFromEntityAssembler
                        .toResourceFromEntity(
                                subscription
                        )
        );
    }

    @GetMapping("/subscriber/{subscriberId}/status")
    @Operation(
            summary = "Get current subscription",
            description = """
                    Returns the subscriber's currently active
                    or cancellation-scheduled subscription.
                    """
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Current subscription found"
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "No current subscription found"
            )
    })
    public ResponseEntity<SubscriptionResource> getSubscriptionStatus(
            @PathVariable UUID subscriberId
    ) {

        var result =
                subscriptionQueryService.handle(
                        new GetSubscriptionStatusQuery(
                                subscriberId
                        )
                );

        if (result.isFailure()) {
            return ResponseEntity
                    .notFound()
                    .build();
        }

        var subscription =
                result.toOptional()
                        .orElseThrow();

        return ResponseEntity.ok(
                SubscriptionResourceFromEntityAssembler
                        .toResourceFromEntity(
                                subscription
                        )
        );
    }

    @GetMapping("/subscriber/{subscriberId}/entitlements")
    @Operation(
            summary = "Get subscription entitlements",
            description = """
                    Returns the effective entitlements enabled
                    by the subscriber's current subscription.
                    """
    )
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Entitlements found"
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Current subscription or entitlements not found"
            )
    })
    public ResponseEntity<EntitlementSetResource> getAvailableEntitlements(
            @PathVariable UUID subscriberId
    ) {

        var result =
                subscriptionQueryService.handle(
                        new GetAvailableEntitlementsQuery(
                                subscriberId
                        )
                );

        if (result.isFailure()) {
            return ResponseEntity
                    .notFound()
                    .build();
        }

        var entitlementSet =
                result.toOptional()
                        .orElseThrow();

        return ResponseEntity.ok(
                EntitlementSetResourceFromEntityAssembler
                        .toResourceFromEntity(
                                entitlementSet
                        )
        );
    }

    private PaymentInitiationResource toPaymentInitiationResource(
            com.healthify.guardian.platform.subscriptions.application.outboundservices.PaymentInitiationResult payment
    ) {

        return new PaymentInitiationResource(
                payment.provider(),
                payment.externalReference(),
                payment.status().name(),
                payment.clientSecret()
        );
    }
}