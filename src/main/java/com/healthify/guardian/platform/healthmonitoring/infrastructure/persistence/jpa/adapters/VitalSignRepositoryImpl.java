package com.healthify.guardian.platform.healthmonitoring.infrastructure.persistence.jpa.adapters;

import com.healthify.guardian.platform.healthmonitoring.domain.model.aggregates.VitalSign;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.CareRecipientProfileId;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.DateRange;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.VitalSignId;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.VitalSignStatistics;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.VitalSignType;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.VitalSignValue;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.WearableDeviceId;
import com.healthify.guardian.platform.healthmonitoring.domain.repositories.VitalSignRepository;
import com.healthify.guardian.platform.healthmonitoring.infrastructure.persistence.jpa.assemblers.VitalSignPersistenceAssembler;
import com.healthify.guardian.platform.healthmonitoring.infrastructure.persistence.jpa.repositories.VitalSignPersistenceRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA adapter for the {@link VitalSignRepository} domain port.
 */
@Repository
public class VitalSignRepositoryImpl implements VitalSignRepository {

    // Shortest interval a sampled history averages: the wearable reports every few seconds
    private static final long MIN_BUCKET_SECONDS = 60;
    // Same scale as the vital_sign_readings.value column
    private static final int VALUE_SCALE = 3;

    private final VitalSignPersistenceRepository persistenceRepository;
    private final ApplicationEventPublisher eventPublisher;
    // The days of a period are the care recipient's days, not UTC ones: an evening reading in Lima is already the
    // next day in UTC
    private final ZoneId zone;

    public VitalSignRepositoryImpl(VitalSignPersistenceRepository persistenceRepository,
                                   ApplicationEventPublisher eventPublisher,
                                   @Value("${health-monitoring.zone-id:America/Lima}") String zoneId) {
        this.persistenceRepository = persistenceRepository;
        this.eventPublisher = eventPublisher;
        this.zone = ZoneId.of(zoneId);
    }

    @Override
    public VitalSign save(VitalSign vitalSign) {
        var savedEntity = persistenceRepository.save(VitalSignPersistenceAssembler.toPersistenceFromDomain(vitalSign));
        vitalSign.domainEvents().forEach(eventPublisher::publishEvent);
        vitalSign.clearDomainEvents();
        return VitalSignPersistenceAssembler.toDomainFromPersistence(savedEntity);
    }

    @Override
    public List<VitalSign> saveAll(List<VitalSign> vitalSigns) {
        // Persist every reading before publishing any event, so handlers looking at recent
        // readings (tolerance rule) see the whole batch
        var savedEntities = persistenceRepository.saveAll(vitalSigns.stream().map(VitalSignPersistenceAssembler::toPersistenceFromDomain).toList());
        vitalSigns.forEach(vitalSign -> {
            vitalSign.domainEvents().forEach(eventPublisher::publishEvent);
            vitalSign.clearDomainEvents();
        });
        return savedEntities.stream().map(VitalSignPersistenceAssembler::toDomainFromPersistence).toList();
    }

    @Override
    public Optional<VitalSign> findById(VitalSignId id) {
        return persistenceRepository.findById(id.value()).map(VitalSignPersistenceAssembler::toDomainFromPersistence);
    }

    @Override
    public Optional<VitalSign> findLatestByCareRecipientProfileIdAndVitalSignType(
            CareRecipientProfileId careRecipientProfileId, VitalSignType vitalSignType) {
        return persistenceRepository
                .findFirstByCareRecipientProfileIdAndVitalSignTypeAndEmittedAtIsNotNullOrderByMeasuredAtDesc(
                        careRecipientProfileId, vitalSignType)
                .map(VitalSignPersistenceAssembler::toDomainFromPersistence);
    }

    @Override
    public List<VitalSign> findRecentByCareRecipientProfileIdAndVitalSignType(
            CareRecipientProfileId careRecipientProfileId, VitalSignType vitalSignType, int count) {
        return persistenceRepository.findByCareRecipientProfileIdAndVitalSignTypeOrderByMeasuredAtDesc(
                        careRecipientProfileId, vitalSignType, PageRequest.of(0, count))
                .stream().map(VitalSignPersistenceAssembler::toDomainFromPersistence).toList();
    }

    @Override
    public List<VitalSign> findByCareRecipientProfileIdAndPeriod(CareRecipientProfileId careRecipientProfileId, DateRange period) {
        var from = period.startInstant(zone);
        var to = period.endInstantExclusive(zone);
        return persistenceRepository
                .findByCareRecipientProfileIdAndMeasuredAtGreaterThanEqualAndMeasuredAtLessThanOrderByMeasuredAtAsc(
                        careRecipientProfileId, from, to)
                .stream().map(VitalSignPersistenceAssembler::toDomainFromPersistence).toList();
    }

    @Override
    public List<VitalSign> findSampledByCareRecipientProfileIdAndPeriod(
            CareRecipientProfileId careRecipientProfileId, DateRange period, int maxPointsPerType) {
        var from = period.startInstant(zone);
        var to = period.endInstantExclusive(zone);
        var bucketSeconds = Math.max(MIN_BUCKET_SECONDS,
                (Duration.between(from, to).toSeconds() + maxPointsPerType - 1) / Math.max(1, maxPointsPerType));
        var readings = new ArrayList<VitalSign>();
        for (var type : VitalSignType.values()) {
            for (var row : persistenceRepository.findBucketAverages(
                    careRecipientProfileId.value(), type.name(), from, to, bucketSeconds)) {
                readings.add(toSampledReading(careRecipientProfileId, type, row));
            }
        }
        readings.sort(Comparator.comparing(VitalSign::getMeasuredAt));
        return readings;
    }

    @Override
    public List<VitalSignStatistics> summarizeByCareRecipientProfileIdAndPeriod(
            CareRecipientProfileId careRecipientProfileId, DateRange period) {
        var from = period.startInstant(zone);
        var to = period.endInstantExclusive(zone);
        var statistics = new ArrayList<VitalSignStatistics>();
        for (var type : VitalSignType.values()) {
            var rows = persistenceRepository.summarize(careRecipientProfileId.value(), type.name(), from, to,
                    type.normalRange().minimum(), type.normalRange().maximum());
            if (rows.isEmpty() || toLong(rows.get(0)[0]) == 0) {
                continue;
            }
            var row = rows.get(0);
            statistics.add(new VitalSignStatistics(type, toLong(row[0]), toDecimal(row[1]), toDecimal(row[2]),
                    toDecimal(row[3]), toLong(row[4])));
        }
        return statistics;
    }

    // A sampled point is the average of its interval: it is not a stored reading, so its id is derived from the
    // interval and stays the same between two requests
    private static VitalSign toSampledReading(CareRecipientProfileId careRecipientProfileId, VitalSignType type, Object[] row) {
        var measuredAt = toInstant(row[0]);
        var vitalSign = new VitalSign();
        vitalSign.setId(new VitalSignId(UUID.nameUUIDFromBytes(
                ("vital-sign-sample:" + careRecipientProfileId.value() + ":" + type.name() + ":" + measuredAt)
                        .getBytes(StandardCharsets.UTF_8))));
        vitalSign.setWearableDeviceId(new WearableDeviceId((UUID) row[4]));
        vitalSign.setCareRecipientProfileId(careRecipientProfileId);
        vitalSign.setVitalSignType(type);
        vitalSign.setValue(new VitalSignValue(toDecimal(row[3]).setScale(VALUE_SCALE, RoundingMode.HALF_UP)));
        vitalSign.setMeasuredAt(measuredAt);
        vitalSign.setReceivedAt(toInstant(row[1]));
        vitalSign.setEmittedAt(row[2] == null ? null : toInstant(row[2]));
        return vitalSign;
    }

    private static Instant toInstant(Object value) {
        return switch (value) {
            case Instant instant -> instant;
            case OffsetDateTime offsetDateTime -> offsetDateTime.toInstant();
            case Timestamp timestamp -> timestamp.toInstant();
            default -> throw new IllegalStateException("Unexpected timestamp type: " + value.getClass());
        };
    }

    private static BigDecimal toDecimal(Object value) {
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

    private static long toLong(Object value) {
        return ((Number) value).longValue();
    }

    @Override
    public boolean existsByWearableDeviceIdAndVitalSignTypeAndMeasuredAt(
            WearableDeviceId wearableDeviceId, VitalSignType vitalSignType, Instant measuredAt) {
        return persistenceRepository.existsByWearableDeviceIdAndVitalSignTypeAndMeasuredAt(
                wearableDeviceId.value(), vitalSignType, measuredAt);
    }
}
