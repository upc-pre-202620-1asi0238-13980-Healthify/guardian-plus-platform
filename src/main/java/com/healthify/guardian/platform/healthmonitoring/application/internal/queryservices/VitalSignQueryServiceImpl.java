package com.healthify.guardian.platform.healthmonitoring.application.internal.queryservices;

import com.healthify.guardian.platform.healthmonitoring.application.queryservices.VitalSignQueryService;
import com.healthify.guardian.platform.healthmonitoring.domain.model.aggregates.VitalSign;
import com.healthify.guardian.platform.healthmonitoring.domain.model.queries.GetLiveVitalSignsByCareRecipientProfileIdQuery;
import com.healthify.guardian.platform.healthmonitoring.domain.model.queries.GetVitalSignsByCareRecipientProfileIdAndPeriodQuery;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.VitalSignId;
import com.healthify.guardian.platform.healthmonitoring.domain.model.valueobjects.VitalSignType;
import com.healthify.guardian.platform.healthmonitoring.domain.repositories.VitalSignRepository;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Application service that resolves vital sign read queries.
 */
@Service
public class VitalSignQueryServiceImpl implements VitalSignQueryService {

    // Enough for a chart of any period, and a response of a few hundred kilobytes at most
    static final int HISTORY_POINTS_PER_TYPE = 288;

    private final VitalSignRepository vitalSignRepository;

    public VitalSignQueryServiceImpl(VitalSignRepository vitalSignRepository) {
        this.vitalSignRepository = vitalSignRepository;
    }

    @Override
    public List<VitalSign> handle(GetLiveVitalSignsByCareRecipientProfileIdQuery query) {
        return Arrays.stream(VitalSignType.values())
                .map(type -> vitalSignRepository.findLatestByCareRecipientProfileIdAndVitalSignType(
                        query.careRecipientProfileId(), type))
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public List<VitalSign> handle(GetVitalSignsByCareRecipientProfileIdAndPeriodQuery query) {
        // The wearable reports every few seconds: a raw week is hundreds of thousands of readings, so the
        // history returns them averaged into at most HISTORY_POINTS_PER_TYPE points per vital sign type
        return vitalSignRepository.findSampledByCareRecipientProfileIdAndPeriod(
                query.careRecipientProfileId(), query.dateRange(), HISTORY_POINTS_PER_TYPE);
    }

    @Override
    public Optional<VitalSign> findById(VitalSignId vitalSignId) {
        return vitalSignRepository.findById(vitalSignId);
    }
}
