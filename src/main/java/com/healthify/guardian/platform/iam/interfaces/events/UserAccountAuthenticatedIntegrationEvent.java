package com.healthify.guardian.platform.iam.interfaces.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Integration event notifying other contexts that an account signed in (password and OTP, or Google), right before
 * its session token is issued, so they can make sure what the account needs exists.
 *
 * @param userAccountId   the account that signed in
 * @param authenticatedAt when it signed in
 */
public record UserAccountAuthenticatedIntegrationEvent(UUID userAccountId, Instant authenticatedAt) {
}
