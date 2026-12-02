package com.healthify.guardian.platform.healthmonitoring.infrastructure.persistence.jpa.repositories;

import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.CareRecipientProfileId;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.VitalSignType;
import com.healthify.guardian.platform.healthmonitoring.infrastructure.persistence.jpa.entities.VitalSignPersistenceEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data repository for vital sign reading persistence entities.
 */
@Repository
public interface VitalSignPersistenceRepository extends JpaRepository<VitalSignPersistenceEntity, UUID> {

    Optional<VitalSignPersistenceEntity> findFirstByCareRecipientProfileIdAndVitalSignTypeAndEmittedAtIsNotNullOrderByMeasuredAtDesc(
            CareRecipientProfileId careRecipientProfileId, VitalSignType vitalSignType);

    List<VitalSignPersistenceEntity> findByCareRecipientProfileIdAndVitalSignTypeOrderByMeasuredAtDesc(
            CareRecipientProfileId careRecipientProfileId, VitalSignType vitalSignType, Pageable pageable);

    List<VitalSignPersistenceEntity> findByCareRecipientProfileIdAndMeasuredAtGreaterThanEqualAndMeasuredAtLessThanOrderByMeasuredAtAsc(
            CareRecipientProfileId careRecipientProfileId, Instant from, Instant to);

    /**
     * Averages the readings of one type into intervals of {@code bucketSeconds}, oldest first. Each row is
     * {@code measured_at, received_at, emitted_at, value, wearable_device_id}: the latest instants of the
     * interval, its average value and the device of its latest reading.
     */
    @Query(value = """
            SELECT max(r.measured_at) AS measured_at,
                   max(r.received_at) AS received_at,
                   max(r.emitted_at) AS emitted_at,
                   avg(r.value) AS value,
                   (array_agg(r.wearable_device_id ORDER BY r.measured_at DESC))[1] AS wearable_device_id
            FROM vital_sign_readings r
            WHERE r.care_recipient_profile_id = :careRecipientProfileId
              AND r.vital_sign_type = :vitalSignType
              AND r.measured_at >= :fromInstant
              AND r.measured_at < :toInstant
            GROUP BY floor(extract(epoch FROM r.measured_at) / :bucketSeconds)
            ORDER BY 1
            """, nativeQuery = true)
    List<Object[]> findBucketAverages(@Param("careRecipientProfileId") UUID careRecipientProfileId,
                                      @Param("vitalSignType") String vitalSignType,
                                      @Param("fromInstant") Instant from,
                                      @Param("toInstant") Instant to,
                                      @Param("bucketSeconds") long bucketSeconds);

    /**
     * Statistics of the readings of one type within a period. The single row is
     * {@code count, avg, min, max, out_of_range}, where out of range means below {@code normalMin}
     * or above {@code normalMax}.
     */
    @Query(value = """
            SELECT count(*) AS readings,
                   avg(r.value) AS average,
                   min(r.value) AS minimum,
                   max(r.value) AS maximum,
                   count(*) FILTER (WHERE r.value < :normalMin OR r.value > :normalMax) AS out_of_range
            FROM vital_sign_readings r
            WHERE r.care_recipient_profile_id = :careRecipientProfileId
              AND r.vital_sign_type = :vitalSignType
              AND r.measured_at >= :fromInstant
              AND r.measured_at < :toInstant
            """, nativeQuery = true)
    List<Object[]> summarize(@Param("careRecipientProfileId") UUID careRecipientProfileId,
                             @Param("vitalSignType") String vitalSignType,
                             @Param("fromInstant") Instant from,
                             @Param("toInstant") Instant to,
                             @Param("normalMin") BigDecimal normalMin,
                             @Param("normalMax") BigDecimal normalMax);

    boolean existsByWearableDeviceIdAndVitalSignTypeAndMeasuredAt(UUID wearableDeviceId, VitalSignType vitalSignType, Instant measuredAt);
}
