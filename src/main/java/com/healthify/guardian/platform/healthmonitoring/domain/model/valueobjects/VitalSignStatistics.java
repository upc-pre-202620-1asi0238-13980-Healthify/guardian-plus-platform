package com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects;

import com.healthify.guardian.platform.healthmonitoring.domain.model.aggregates.VitalSign;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

/**
 * Statistics of the readings of one vital sign type within a period: how many there were, their
 * average, minimum and maximum, and how many left the normal range of the type.
 *
 * <p>The database computes them for long periods, so a report never has to load every raw reading.</p>
 *
 * @param vitalSignType   type the readings belong to
 * @param readingsCount   number of readings, always positive
 * @param average         average value
 * @param minimum         lowest value
 * @param maximum         highest value
 * @param outOfRangeCount readings outside {@link VitalSignType#normalRange()}
 */
public record VitalSignStatistics(VitalSignType vitalSignType, long readingsCount, BigDecimal average,
                                  BigDecimal minimum, BigDecimal maximum, long outOfRangeCount) {

    private static final String EMPTY_KEY = "vital-sign-summary.values.empty";

    public VitalSignStatistics {
        if (vitalSignType == null || readingsCount <= 0 || average == null || minimum == null || maximum == null
                || outOfRangeCount < 0 || outOfRangeCount > readingsCount) {
            throw new IllegalArgumentException(EMPTY_KEY);
        }
    }

    /**
     * Computes the statistics from readings already in memory.
     *
     * @param vitalSignType type the readings belong to
     * @param readings      readings of that type, never empty
     */
    public static VitalSignStatistics of(VitalSignType vitalSignType, List<VitalSign> readings) {
        if (readings == null || readings.isEmpty()) {
            throw new IllegalArgumentException(EMPTY_KEY);
        }
        var values = readings.stream().map(reading -> reading.getValue().value()).toList();
        var sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        var average = sum.divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP);
        var outOfRange = readings.stream()
                .filter(reading -> vitalSignType.classify(reading.getValue()).isOutOfRange())
                .count();
        return new VitalSignStatistics(vitalSignType, values.size(), average,
                values.stream().min(Comparator.naturalOrder()).orElseThrow(),
                values.stream().max(Comparator.naturalOrder()).orElseThrow(),
                outOfRange);
    }
}
