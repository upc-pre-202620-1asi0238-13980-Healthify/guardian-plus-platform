package com.healthify.guardian.platform.subscriptions.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

@Schema(description = "The more expensive plan to move to; the price difference for the rest of the period is paid now")
public record PlanChangePaymentResource(
        @NotNull UUID newPlanId
) {
}
