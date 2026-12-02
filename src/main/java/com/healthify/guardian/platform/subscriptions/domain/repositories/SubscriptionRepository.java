package com.healthify.guardian.platform.subscriptions.domain.repositories;

import com.healthify.guardian.platform.subscriptions.domain.model.aggregates.Subscription;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriberId;
import com.healthify.guardian.platform.subscriptions.domain.model.valueobjects.SubscriptionId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SubscriptionRepository {

    Optional<Subscription> findById(
            SubscriptionId id);

    Optional<Subscription> findActiveBySubscriberId(
            SubscriberId subscriberId);

    /**
     * The subscription the subscriber has now: active, being cancelled or waiting for its first payment.
     */
    Optional<Subscription> findCurrentBySubscriberId(
            SubscriberId subscriberId);

    Subscription save(
            Subscription subscription);

    /**
     * Active subscriptions whose period ended with a plan change scheduled for that moment.
     */
    List<SubscriptionId> findIdsWithScheduledPlanChangeDue(
            Instant currentDate);
}